package cn.sec.hn.lqedu.contract;

import cn.sec.hn.lqedu.audit.AuditLogService;
import cn.sec.hn.lqedu.common.dto.IdentityResponse;
import cn.sec.hn.lqedu.common.error.ApiException;
import cn.sec.hn.lqedu.iam.AuthenticatedIdentity;
import cn.sec.hn.lqedu.iam.ExternalIdentityLoginService;
import cn.sec.hn.lqedu.iam.IdpContext;
import cn.sec.hn.lqedu.iam.IdpResolver;
import cn.sec.hn.lqedu.iam.OrganizationAuthController;
import cn.sec.hn.lqedu.iam.OrganizationAuthService;
import cn.sec.hn.lqedu.iam.SamlService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.bouncycastle.x509.X509V3CertificateGenerator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

import javax.xml.crypto.dsig.CanonicalizationMethod;
import javax.xml.crypto.dsig.DigestMethod;
import javax.xml.crypto.dsig.Reference;
import javax.xml.crypto.dsig.SignatureMethod;
import javax.xml.crypto.dsig.SignedInfo;
import javax.xml.crypto.dsig.Transform;
import javax.xml.crypto.dsig.XMLSignatureFactory;
import javax.xml.crypto.dsig.dom.DOMSignContext;
import javax.xml.crypto.dsig.keyinfo.KeyInfo;
import javax.xml.crypto.dsig.keyinfo.KeyInfoFactory;
import javax.xml.crypto.dsig.keyinfo.X509Data;
import javax.xml.crypto.dsig.spec.C14NMethodParameterSpec;
import javax.xml.crypto.dsig.spec.TransformParameterSpec;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.transform.Transformer;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.StringWriter;
import java.math.BigInteger;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.cert.X509Certificate;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.zip.Inflater;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * SAML 契约：AuthnRequest 必须携带正确的 SP/ACS/RelayState；
 * 回调必须校验断言/响应签名、Audience、时效与 InResponseTo。
 */
@SuppressWarnings("deprecation")
class SamlAuthControllerContractTest {

    private static final String SAML_PROTOCOL = "urn:oasis:names:tc:SAML:2.0:protocol";
    private static final String SAML_ASSERTION = "urn:oasis:names:tc:SAML:2.0:assertion";
    private static final String STATUS_SUCCESS = "urn:oasis:names:tc:SAML:2.0:status:Success";
    private static final String BEARER = "urn:oasis:names:tc:SAML:2.0:cm:bearer";
    private static final String IDP_ENTITY = "https://idp.example/saml";
    private static final String SP_ENTITY = "https://edu.example/saml";

    private final UUID organizationId = UUID.fromString("aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa");
    private final UUID idpId = UUID.fromString("bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb");
    private final String redirectUri = "https://edu.example/saml/callback";
    private final ObjectMapper objectMapper = new ObjectMapper();

    private KeyPair keyPair;
    private X509Certificate certificate;
    private ExternalIdentityLoginService loginService;
    private AuditLogService auditLogService;
    private SamlService samlService;
    private MockMvc mockMvc;
    private IdpContext idp;
    private String requestId;

    @BeforeEach
    void setUp() throws Exception {
        KeyPairGenerator keyGenerator = KeyPairGenerator.getInstance("RSA");
        keyGenerator.initialize(2048);
        keyPair = keyGenerator.generateKeyPair();

        X509V3CertificateGenerator certificateGenerator = new X509V3CertificateGenerator();
        javax.security.auth.x500.X500Principal subject =
                new javax.security.auth.x500.X500Principal("CN=lqedu-saml-test");
        certificateGenerator.setSerialNumber(BigInteger.valueOf(System.currentTimeMillis()));
        certificateGenerator.setIssuerDN(subject);
        certificateGenerator.setSubjectDN(subject);
        certificateGenerator.setNotBefore(Date.from(Instant.now().minusSeconds(300)));
        certificateGenerator.setNotAfter(Date.from(Instant.now().plusSeconds(86400 * 365)));
        certificateGenerator.setPublicKey(keyPair.getPublic());
        certificateGenerator.setSignatureAlgorithm("SHA256withRSA");
        certificate = certificateGenerator.generate(keyPair.getPrivate());

        IdpResolver idpResolver = mock(IdpResolver.class);
        loginService = mock(ExternalIdentityLoginService.class);
        auditLogService = mock(AuditLogService.class);
        idp = new IdpContext(
                organizationId, "hnu", "湖南大学", idpId, "console-idp",
                "校园 SAML", "SAML", "REDIRECT",
                "https://idp.example/saml/sso", SP_ENTITY, null,
                Map.of(
                        "ssoUrl", "https://idp.example/saml/sso",
                        "spEntityId", SP_ENTITY,
                        "audience", SP_ENTITY,
                        "idpEntityId", IDP_ENTITY,
                        "certificate", pem(certificate),
                        "roleAttribute", "role",
                        "teacherRoleValues", "teacher,staff"));
        when(idpResolver.requireActive("hnu", idpId.toString())).thenReturn(idp);
        samlService = new SamlService();
        OrganizationAuthService authService = new OrganizationAuthService(
                mock(JdbcTemplate.class), idpResolver, loginService, List.of(samlService));
        mockMvc = MockMvcBuilders.standaloneSetup(
                        new OrganizationAuthController(authService, auditLogService))
                .build();
    }

    @Test
    void authorizeBuildsRedirectAuthnRequest() throws Exception {
        String state = authorize();

        assertThat(state).isEqualTo("state-1");
        Map<String, String> query = lastAuthorizationQuery;
        assertThat(query.get("RelayState")).isEqualTo("state-1");
        assertThat(query.get("SAMLRequest")).isNotBlank();

        Document request = parseXml(inflate(query.get("SAMLRequest")));
        Element authnRequest = request.getDocumentElement();
        assertThat(authnRequest.getNamespaceURI()).isEqualTo(SAML_PROTOCOL);
        assertThat(authnRequest.getLocalName()).isEqualTo("AuthnRequest");
        assertThat(authnRequest.getAttribute("Destination"))
                .isEqualTo("https://idp.example/saml/sso");
        assertThat(authnRequest.getAttribute("AssertionConsumerServiceURL")).isEqualTo(redirectUri);
        assertThat(authnRequest.getAttribute("ProtocolBinding"))
                .isEqualTo("urn:oasis:names:tc:SAML:2.0:bindings:HTTP-POST");
        assertThat(child(authnRequest, SAML_ASSERTION, "Issuer").getTextContent())
                .isEqualTo(SP_ENTITY);
        assertThat(authnRequest.getAttribute("ID")).isEqualTo(requestId);
    }

    @Test
    void callbackValidatesSignatureAudienceAndTime() throws Exception {
        String state = authorize();
        String response = signedResponse(
                Instant.now().plusSeconds(300), SP_ENTITY, "alice", requestId, false);

        UUID userId = UUID.randomUUID();
        when(loginService.login(eq(idp), any())).thenReturn(new IdentityResponse(
                userId, "hnu_T001", List.of(), List.of(), null, "ACTIVE", false, false));

        mockMvc.perform(post("/api/auth/callback")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"orgCode\":\"hnu\",\"idpId\":\"" + idpId
                                + "\",\"code\":\"" + response
                                + "\",\"state\":\"" + state
                                + "\",\"redirectUri\":\"" + redirectUri + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("hnu_T001"));

        ArgumentCaptor<AuthenticatedIdentity> identity =
                ArgumentCaptor.forClass(AuthenticatedIdentity.class);
        verify(loginService).login(eq(idp), identity.capture());
        assertThat(identity.getValue().provider()).isEqualTo("saml");
        assertThat(identity.getValue().externalSubjectId()).isEqualTo("alice");
        assertThat(identity.getValue().employeeNo()).isEqualTo("T001");
        assertThat(identity.getValue().displayName()).isEqualTo("Alice Zhang");
        assertThat(identity.getValue().email()).isEqualTo("alice@hnu.edu.cn");
        assertThat(identity.getValue().departmentInfo()).contains("信息学院");
        assertThat(identity.getValue().role().name()).isEqualTo("teacher");
        assertThat(identity.getValue().displayLabel()).isEqualTo("SAML");
        verify(auditLogService).recordLogin(any(IdentityResponse.class), eq("身份源登录"),
                eq(true), eq(null), eq("hnu/" + idpId), any());
    }

    @Test
    void callbackRejectsTamperedAssertionSignature() throws Exception {
        authorize();
        String response = signedResponse(
                Instant.now().plusSeconds(300), SP_ENTITY, "alice", requestId, true);

        Throwable thrown = catchThrowable(
                () -> samlService.authenticate(idp, response, redirectUri, "state-1"));
        assertThat(thrown).isInstanceOf(ApiException.class);
        assertThat(((ApiException) thrown).status()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(thrown).hasMessageContaining("签名");
        verifyNoInteractions(loginService);
    }

    @Test
    void callbackRejectsWrongAudience() throws Exception {
        authorize();
        String response = signedResponse(
                Instant.now().plusSeconds(300), "https://other.example/sp", "alice",
                requestId, false);

        assertThatThrownBy(() -> samlService.authenticate(idp, response, redirectUri, "state-1"))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("Audience");
        verifyNoInteractions(loginService);
    }

    @Test
    void callbackRejectsExpiredAssertion() throws Exception {
        authorize();
        String response = signedResponse(
                Instant.now().minusSeconds(300), SP_ENTITY, "alice", requestId, false);

        assertThatThrownBy(() -> samlService.authenticate(idp, response, redirectUri, "state-1"))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("过期");
        verifyNoInteractions(loginService);
    }

    @Test
    void callbackRejectsWrongInResponseTo() throws Exception {
        authorize();
        String response = signedResponse(
                Instant.now().plusSeconds(300), SP_ENTITY, "alice", "_wrong-request", false);

        assertThatThrownBy(() -> samlService.authenticate(idp, response, redirectUri, "state-1"))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("SubjectConfirmation");
        verifyNoInteractions(loginService);
    }

    private Map<String, String> lastAuthorizationQuery;

    private String authorize() throws Exception {
        MvcResult result = mockMvc.perform(post("/api/auth/authorize")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"orgCode\":\"hnu\",\"idpId\":\"" + idpId
                                + "\",\"redirectUri\":\"" + redirectUri
                                + "\",\"state\":\"state-1\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mode").value("REDIRECT"))
                .andReturn();
        JsonNode body = objectMapper.readTree(result.getResponse().getContentAsString());
        lastAuthorizationQuery = query(URI.create(body.path("authorizationUrl").asText()));
        Document request = parseXml(inflate(lastAuthorizationQuery.get("SAMLRequest")));
        requestId = request.getDocumentElement().getAttribute("ID");
        return lastAuthorizationQuery.get("RelayState");
    }

    private String signedResponse(
            Instant notOnOrAfter,
            String audience,
            String nameId,
            String inResponseTo,
            boolean tamper
    ) throws Exception {
        String now = Instant.now().truncatedTo(ChronoUnit.SECONDS).toString();
        String notBefore = Instant.now().minusSeconds(60)
                .truncatedTo(ChronoUnit.SECONDS).toString();
        String expiry = notOnOrAfter.truncatedTo(ChronoUnit.SECONDS).toString();
        String xml = """
                <samlp:Response xmlns:samlp="urn:oasis:names:tc:SAML:2.0:protocol"
                    xmlns:saml="urn:oasis:names:tc:SAML:2.0:assertion"
                    ID="_response-1" Version="2.0" IssueInstant="%s" Destination="%s">
                  <saml:Issuer>%s</saml:Issuer>
                  <samlp:Status>
                    <samlp:StatusCode Value="%s"/>
                  </samlp:Status>
                  <saml:Assertion ID="_assertion-1" Version="2.0" IssueInstant="%s">
                    <saml:Issuer>%s</saml:Issuer>
                    <saml:Subject>
                      <saml:NameID Format="urn:oasis:names:tc:SAML:1.1:nameid-format:unspecified">%s</saml:NameID>
                      <saml:SubjectConfirmation Method="%s">
                        <saml:SubjectConfirmationData InResponseTo="%s" Recipient="%s" NotOnOrAfter="%s"/>
                      </saml:SubjectConfirmation>
                    </saml:Subject>
                    <saml:Conditions NotBefore="%s" NotOnOrAfter="%s">
                      <saml:AudienceRestriction>
                        <saml:Audience>%s</saml:Audience>
                      </saml:AudienceRestriction>
                    </saml:Conditions>
                    <saml:AuthnStatement AuthnInstant="%s" SessionNotOnOrAfter="%s">
                      <saml:AuthnContext>
                        <saml:AuthnContextClassRef>urn:oasis:names:tc:SAML:2.0:ac:classes:PasswordProtectedTransport</saml:AuthnContextClassRef>
                      </saml:AuthnContext>
                    </saml:AuthnStatement>
                    <saml:AttributeStatement>
                      <saml:Attribute Name="displayName">
                        <saml:AttributeValue>Alice Zhang</saml:AttributeValue>
                      </saml:Attribute>
                      <saml:Attribute Name="mail">
                        <saml:AttributeValue>alice@hnu.edu.cn</saml:AttributeValue>
                      </saml:Attribute>
                      <saml:Attribute Name="employeeNumber">
                        <saml:AttributeValue>T001</saml:AttributeValue>
                      </saml:Attribute>
                      <saml:Attribute Name="department">
                        <saml:AttributeValue>信息学院</saml:AttributeValue>
                      </saml:Attribute>
                      <saml:Attribute Name="role">
                        <saml:AttributeValue>student</saml:AttributeValue>
                        <saml:AttributeValue>teacher</saml:AttributeValue>
                      </saml:Attribute>
                    </saml:AttributeStatement>
                  </saml:Assertion>
                </samlp:Response>
                """.formatted(
                now, redirectUri, IDP_ENTITY, STATUS_SUCCESS, now, IDP_ENTITY,
                nameId, BEARER, inResponseTo, redirectUri, expiry,
                notBefore, expiry, audience, now, expiry);

        Document document = parseXml(xml);
        Element assertion = child(document.getDocumentElement(), SAML_ASSERTION, "Assertion");
        signAssertion(assertion);
        if (tamper) {
            Element assertionNameId = child(
                    child(assertion, SAML_ASSERTION, "Subject"), SAML_ASSERTION, "NameID");
            assertionNameId.setTextContent("mallory");
        }
        return Base64.getEncoder().encodeToString(serialize(document).getBytes(StandardCharsets.UTF_8));
    }

    private void signAssertion(Element assertion) throws Exception {
        Element subject = child(assertion, SAML_ASSERTION, "Subject");
        XMLSignatureFactory factory = XMLSignatureFactory.getInstance("DOM");
        Reference reference = factory.newReference(
                "#" + assertion.getAttribute("ID"),
                factory.newDigestMethod(DigestMethod.SHA256, null),
                List.of(
                        factory.newTransform(Transform.ENVELOPED, (TransformParameterSpec) null),
                        factory.newTransform(
                                CanonicalizationMethod.EXCLUSIVE, (C14NMethodParameterSpec) null)),
                null,
                null);
        SignedInfo signedInfo = factory.newSignedInfo(
                factory.newCanonicalizationMethod(
                        CanonicalizationMethod.EXCLUSIVE, (C14NMethodParameterSpec) null),
                factory.newSignatureMethod(SignatureMethod.RSA_SHA256, null),
                List.of(reference));
        KeyInfoFactory keyInfoFactory = factory.getKeyInfoFactory();
        X509Data x509Data = keyInfoFactory.newX509Data(List.of(certificate));
        KeyInfo keyInfo = keyInfoFactory.newKeyInfo(List.of(x509Data));
        DOMSignContext context = new DOMSignContext(
                keyPair.getPrivate(), assertion, subject);
        context.setDefaultNamespacePrefix("ds");
        context.setIdAttributeNS(assertion, null, "ID");
        factory.newXMLSignature(signedInfo, keyInfo).sign(context);
    }

    private Document parseXml(String xml) throws Exception {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(true);
        return factory.newDocumentBuilder().parse(
                new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
    }

    private String serialize(Document document) throws Exception {
        TransformerFactory factory = TransformerFactory.newInstance();
        Transformer transformer = factory.newTransformer();
        transformer.setOutputProperty(javax.xml.transform.OutputKeys.OMIT_XML_DECLARATION, "yes");
        StringWriter writer = new StringWriter();
        transformer.transform(new DOMSource(document), new StreamResult(writer));
        return writer.toString();
    }

    private String inflate(String encoded) throws Exception {
        Inflater inflater = new Inflater(true);
        try {
            inflater.setInput(Base64.getDecoder().decode(encoded));
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            byte[] buffer = new byte[1024];
            while (!inflater.finished()) {
                int length = inflater.inflate(buffer);
                output.write(buffer, 0, length);
            }
            return output.toString(StandardCharsets.UTF_8);
        } finally {
            inflater.end();
        }
    }

    private Map<String, String> query(URI uri) {
        Map<String, String> values = new LinkedHashMap<>();
        String query = uri.getRawQuery();
        if (query == null) {
            return values;
        }
        for (String pair : query.split("&")) {
            String[] parts = pair.split("=", 2);
            if (parts.length == 2) {
                values.put(
                        URLDecoder.decode(parts[0], StandardCharsets.UTF_8),
                        URLDecoder.decode(parts[1], StandardCharsets.UTF_8));
            }
        }
        return values;
    }

    private Element child(Element parent, String namespace, String localName) {
        NodeList nodes = parent.getChildNodes();
        for (int i = 0; i < nodes.getLength(); i++) {
            Node node = nodes.item(i);
            if (node instanceof Element element
                    && namespace.equals(element.getNamespaceURI())
                    && localName.equals(element.getLocalName())) {
                return element;
            }
        }
        return null;
    }

    private String pem(X509Certificate certificate) throws Exception {
        return "-----BEGIN CERTIFICATE-----\n"
                + Base64.getMimeEncoder(64, "\n".getBytes(StandardCharsets.US_ASCII))
                .encodeToString(certificate.getEncoded())
                + "\n-----END CERTIFICATE-----";
    }
}