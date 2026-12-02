package cn.sec.hn.lqedu.iam;

import cn.sec.hn.lqedu.common.dto.AuthRole;
import cn.sec.hn.lqedu.common.error.ApiException;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import org.springframework.stereotype.Service;
import org.xml.sax.InputSource;

import javax.xml.XMLConstants;
import javax.xml.crypto.dsig.CanonicalizationMethod;
import javax.xml.crypto.dsig.DigestMethod;
import javax.xml.crypto.dsig.Reference;
import javax.xml.crypto.dsig.SignatureMethod;
import javax.xml.crypto.dsig.SignedInfo;
import javax.xml.crypto.dsig.Transform;
import javax.xml.crypto.dsig.XMLSignature;
import javax.xml.crypto.dsig.XMLSignatureFactory;
import javax.xml.crypto.dsig.dom.DOMValidateContext;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.PublicKey;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.zip.Deflater;

/**
 * SAML 2.0 SP 发起登录适配器。
 *
 * <p>授权阶段生成 HTTP-Redirect AuthnRequest；回调阶段接收 HTTP-POST
 * SAMLResponse，校验响应/断言签名、Issuer、Audience、NotBefore/NotOnOrAfter、
 * InResponseTo 和 SubjectConfirmation，然后统一交给账号落库。</p>
 *
 * <p>签名验证使用配置的 IdP 证书或公钥，不信任 XML 内的 KeyInfo；
 * 同时拒绝重复 ID、非白名单签名/摘要算法和签名覆盖范围不匹配的响应。</p>
 */
@Service
public class SamlService implements IdpAuthenticator {

    private static final String SAML_PROTOCOL = "urn:oasis:names:tc:SAML:2.0:protocol";
    private static final String SAML_ASSERTION = "urn:oasis:names:tc:SAML:2.0:assertion";
    private static final String DSIG = "http://www.w3.org/2000/09/xmldsig#";
    private static final String STATUS_SUCCESS = "urn:oasis:names:tc:SAML:2.0:status:Success";
    private static final String BEARER = "urn:oasis:names:tc:SAML:2.0:cm:bearer";
    private static final String PROVIDER = "saml";
    private static final String DEFAULT_ROLE_ATTRIBUTE = "role,roles,eduPersonAffiliation";
    private static final String DEFAULT_TEACHER_ROLES = "teacher,staff,faculty,instructor";
    private static final int MAX_RESPONSE_LENGTH = 2_000_000;
    private static final int DEFAULT_CLOCK_SKEW_SECONDS = 60;

    @Override
    public String type() {
        return "SAML";
    }

    @Override
    public String authorizationUrl(IdpContext idp, String redirectUri, String state) {
        String stateText = requireText(state, "SAML state 不能为空。");
        String callback = requireText(redirectUri, "SAML 登录回调地址未配置。");
        String ssoUrl = firstText(idp.configText("ssoUrl"), idp.endpoint());
        if (ssoUrl == null) {
            throw new ApiException(org.springframework.http.HttpStatus.BAD_REQUEST,
                    "SAML 身份源未配置 SSO 地址。");
        }
        String spEntityId = firstText(
                idp.configText("spEntityId"), idp.configText("audience"), idp.clientId());
        if (spEntityId == null) {
            throw new ApiException(org.springframework.http.HttpStatus.BAD_REQUEST,
                    "SAML 身份源未配置 SP Entity ID。");
        }

        String nameIdFormat = firstText(
                idp.configText("nameIdFormat"),
                "urn:oasis:names:tc:SAML:1.1:nameid-format:unspecified");
        String issueInstant = Instant.now().truncatedTo(ChronoUnit.SECONDS).toString();
        String xml = """
                <samlp:AuthnRequest xmlns:samlp="urn:oasis:names:tc:SAML:2.0:protocol"
                    xmlns:saml="urn:oasis:names:tc:SAML:2.0:assertion"
                    ID="%s" Version="2.0" IssueInstant="%s" Destination="%s"
                    ProtocolBinding="urn:oasis:names:tc:SAML:2.0:bindings:HTTP-POST"
                    AssertionConsumerServiceURL="%s">
                  <saml:Issuer>%s</saml:Issuer>
                  <samlp:NameIDPolicy AllowCreate="true" Format="%s"/>
                </samlp:AuthnRequest>
                """.formatted(
                requestId(idp, stateText),
                escapeXml(issueInstant),
                escapeXml(ssoUrl),
                escapeXml(callback),
                escapeXml(spEntityId),
                escapeXml(nameIdFormat));

        String url = appendQuery(ssoUrl, "SAMLRequest", deflateAndEncode(xml));
        return appendQuery(url, "RelayState", stateText);
    }

    @Override
    public AuthenticatedIdentity authenticate(IdpContext idp, String code, String redirectUri) {
        return authenticate(idp, code, redirectUri, null);
    }

    @Override
    public AuthenticatedIdentity authenticate(
            IdpContext idp, String code, String redirectUri, String state) {
        String responseText = requireText(code, "SAMLResponse 不能为空。");
        String stateText = requireText(state, "SAML state 不能为空。");
        String callback = requireText(redirectUri, "SAML 登录回调地址未配置。");
        String expectedRequestId = requestId(idp, stateText);
        String spEntityId = firstText(
                idp.configText("spEntityId"), idp.configText("audience"), idp.clientId());
        if (spEntityId == null) {
            throw new ApiException(org.springframework.http.HttpStatus.BAD_REQUEST,
                    "SAML 身份源未配置 SP Entity ID。");
        }
        String expectedAudience = firstText(idp.configText("audience"), spEntityId);

        Document document = parseResponse(responseText);
        Element response = document.getDocumentElement();
        if (!SAML_PROTOCOL.equals(response.getNamespaceURI())
                || !"Response".equals(response.getLocalName())) {
            throw unauthorized("SAML 响应根节点不是 Response。");
        }

        checkDestination(response, callback);
        String responseInResponseTo = attribute(response, "InResponseTo");
        if (responseInResponseTo != null && !expectedRequestId.equals(responseInResponseTo)) {
            throw unauthorized("SAML 响应 InResponseTo 不匹配。");
        }
        checkStatus(response);
        String responseIssuer = text(child(response, SAML_ASSERTION, "Issuer"));
        String expectedIdp = firstText(idp.configText("idpEntityId"), idp.configText("issuer"));
        if (expectedIdp != null && responseIssuer != null && !expectedIdp.equals(responseIssuer)) {
            throw unauthorized("SAML 响应 Issuer 不匹配。");
        }

        PublicKey publicKey = publicKey(idp);
        Element responseSignature = singleSignature(response);
        if (responseSignature != null) {
            validateSignature(response, responseSignature, publicKey);
        }

        List<Element> assertions = children(response, SAML_ASSERTION, "Assertion");
        if (assertions.isEmpty()) {
            throw unauthorized("SAML 响应未包含断言。");
        }
        if (assertions.size() > 1) {
            throw unauthorized("SAML 响应包含多个断言，无法安全确定登录身份。");
        }
        Element assertion = assertions.get(0);
        String assertionIssuer = text(child(assertion, SAML_ASSERTION, "Issuer"));
        if (expectedIdp != null && !expectedIdp.equals(assertionIssuer)) {
            throw unauthorized("SAML 断言 Issuer 不匹配。");
        }
        if (responseIssuer != null && assertionIssuer != null
                && !responseIssuer.equals(assertionIssuer)) {
            throw unauthorized("SAML 响应与断言的 Issuer 不一致。");
        }

        Element assertionSignature = singleSignature(assertion);
        if (assertionSignature != null) {
            validateSignature(assertion, assertionSignature, publicKey);
        }
        if (responseSignature == null && assertionSignature == null) {
            throw unauthorized("SAML 响应和断言都没有签名。");
        }

        Instant now = Instant.now();
        Duration skew = Duration.ofSeconds(clockSkewSeconds(idp));
        checkConditions(assertion, expectedAudience, now, skew);
        Element subject = child(assertion, SAML_ASSERTION, "Subject");
        String nameId = subjectNameId(subject);
        checkSubjectConfirmation(subject, expectedRequestId, callback, now, skew);
        checkAuthnStatement(assertion, now, skew);

        Map<String, Object> attributes = attributes(assertion);
        String email = mappedText(idp, attributes, "emailAttribute", "email,mail");
        String employeeNo = mappedText(idp, attributes, "employeeNoAttribute",
                "employeeNumber,employeeNo,uid");
        String displayName = mappedText(idp, attributes, "displayNameAttribute",
                "displayName,name,cn");
        String mobile = mappedText(idp, attributes, "mobileAttribute", "mobile,phone,phoneNumber");
        String avatarUrl = mappedText(idp, attributes, "avatarAttribute", "avatar,picture");
        String schoolName = mappedText(idp, attributes, "schoolAttribute", "school,organization");
        String collegeName = mappedText(idp, attributes, "collegeAttribute", "college");
        String majorName = mappedText(idp, attributes, "majorAttribute", "major");
        String identityNumber = mappedText(idp, attributes, "identityNumberAttribute",
                "identityNumber,identity_number");
        String departmentInfo = joinNonBlank(" / ", schoolName, collegeName, majorName,
                mappedText(idp, attributes, "departmentAttribute", "department,ou"));

        Map<String, Object> rawProfile = new LinkedHashMap<>(attributes);
        rawProfile.put("nameId", nameId);

        return new AuthenticatedIdentity(
                PROVIDER,
                nameId,
                nameId,
                null,
                null,
                idp.organizationCode(),
                employeeNo,
                firstText(employeeNo, nameId),
                firstText(displayName, nameId),
                null,
                avatarUrl,
                mobile,
                email,
                departmentInfo,
                identityNumber,
                schoolName,
                collegeName,
                majorName,
                role(idp, attributes),
                "SAML",
                rawProfile
        );
    }

    private void checkDestination(Element response, String redirectUri) {
        String destination = attribute(response, "Destination");
        if (destination != null && !destination.equals(redirectUri)) {
            throw unauthorized("SAML 响应 Destination 与回调地址不一致。");
        }
    }

    private void checkStatus(Element response) {
        Element status = child(response, SAML_PROTOCOL, "Status");
        Element statusCode = child(status, SAML_PROTOCOL, "StatusCode");
        String value = attribute(statusCode, "Value");
        if (!STATUS_SUCCESS.equals(value)) {
            throw unauthorized("SAML 登录未成功。");
        }
    }

    private void checkConditions(
            Element assertion, String expectedAudience, Instant now, Duration skew) {
        Element conditions = child(assertion, SAML_ASSERTION, "Conditions");
        if (conditions == null) {
            throw unauthorized("SAML 断言缺少 Conditions。");
        }
        checkNotBefore(attribute(conditions, "NotBefore"), now, skew, "SAML Conditions.NotBefore");
        String notOnOrAfter = attribute(conditions, "NotOnOrAfter");
        if (notOnOrAfter == null) {
            throw unauthorized("SAML 断言缺少 Conditions.NotOnOrAfter。");
        }
        checkNotOnOrAfter(notOnOrAfter, now, skew, "SAML Conditions.NotOnOrAfter");

        List<Element> restrictions = children(conditions, SAML_ASSERTION, "AudienceRestriction");
        boolean audienceMatched = false;
        for (Element restriction : restrictions) {
            for (Element audience : children(restriction, SAML_ASSERTION, "Audience")) {
                if (expectedAudience.equals(text(audience))) {
                    audienceMatched = true;
                }
            }
        }
        if (!audienceMatched) {
            throw unauthorized("SAML 断言 Audience 不匹配。");
        }
    }

    private void checkSubjectConfirmation(
            Element subject, String expectedRequestId, String redirectUri, Instant now, Duration skew) {
        if (subject == null) {
            throw unauthorized("SAML 断言缺少 Subject。");
        }
        for (Element confirmation : children(subject, SAML_ASSERTION, "SubjectConfirmation")) {
            if (!BEARER.equals(attribute(confirmation, "Method"))) {
                continue;
            }
            Element data = child(confirmation, SAML_ASSERTION, "SubjectConfirmationData");
            if (data == null) {
                continue;
            }
            String inResponseTo = attribute(data, "InResponseTo");
            if (!expectedRequestId.equals(inResponseTo)) {
                continue;
            }
            String recipient = attribute(data, "Recipient");
            if (recipient != null && !recipient.equals(redirectUri)) {
                continue;
            }
            String notOnOrAfter = attribute(data, "NotOnOrAfter");
            if (notOnOrAfter == null) {
                continue;
            }
            try {
                checkNotOnOrAfter(notOnOrAfter, now, skew,
                        "SAML SubjectConfirmationData.NotOnOrAfter");
            } catch (ApiException exception) {
                continue;
            }
            String notBefore = attribute(data, "NotBefore");
            if (notBefore != null) {
                try {
                    checkNotBefore(notBefore, now, skew, "SAML SubjectConfirmationData.NotBefore");
                } catch (ApiException exception) {
                    continue;
                }
            }
            return;
        }
        throw unauthorized("SAML 断言缺少有效的 Bearer SubjectConfirmation。");
    }

    private void checkAuthnStatement(Element assertion, Instant now, Duration skew) {
        Element authnStatement = child(assertion, SAML_ASSERTION, "AuthnStatement");
        if (authnStatement == null) {
            return;
        }
        String sessionNotOnOrAfter = attribute(authnStatement, "SessionNotOnOrAfter");
        if (sessionNotOnOrAfter != null) {
            checkNotOnOrAfter(sessionNotOnOrAfter, now, skew,
                    "SAML AuthnStatement.SessionNotOnOrAfter");
        }
    }

    private String subjectNameId(Element subject) {
        Element nameId = child(subject, SAML_ASSERTION, "NameID");
        String value = text(nameId);
        if (value == null) {
            throw unauthorized("SAML 断言缺少 NameID。");
        }
        return value;
    }

    private void checkNotBefore(String value, Instant now, Duration skew, String field) {
        if (value == null) {
            return;
        }
        Instant instant = parseInstant(value, field);
        if (instant.isAfter(now.plus(skew))) {
            throw unauthorized(field + " 尚未生效。");
        }
    }

    private void checkNotOnOrAfter(String value, Instant now, Duration skew, String field) {
        Instant instant = parseInstant(value, field);
        if (!instant.isAfter(now.minus(skew))) {
            throw unauthorized(field + " 已过期。");
        }
    }

    private Instant parseInstant(String value, String field) {
        try {
            return OffsetDateTime.parse(value).toInstant();
        } catch (DateTimeParseException ignored) {
            try {
                return Instant.parse(value);
            } catch (DateTimeParseException exception) {
                throw unauthorized(field + " 时间格式无效。");
            }
        }
    }

    private int clockSkewSeconds(IdpContext idp) {
        String configured = idp.configText("clockSkewSeconds");
        if (configured == null) {
            return DEFAULT_CLOCK_SKEW_SECONDS;
        }
        try {
            return Math.max(0, Integer.parseInt(configured));
        } catch (NumberFormatException exception) {
            return DEFAULT_CLOCK_SKEW_SECONDS;
        }
    }

    private Map<String, Object> attributes(Element assertion) {
        Map<String, Object> result = new LinkedHashMap<>();
        Element statement = child(assertion, SAML_ASSERTION, "AttributeStatement");
        if (statement == null) {
            return result;
        }
        for (Element attribute : children(statement, SAML_ASSERTION, "Attribute")) {
            String name = firstText(attribute(attribute, "Name"), attribute(attribute, "FriendlyName"));
            if (name == null) {
                continue;
            }
            List<String> values = new ArrayList<>();
            for (Element value : children(attribute, SAML_ASSERTION, "AttributeValue")) {
                String text = text(value);
                if (text != null) {
                    values.add(text);
                }
            }
            result.put(name, values);
            String friendly = attribute(attribute, "FriendlyName");
            if (friendly != null && !friendly.equals(name)) {
                result.put(friendly, values);
            }
        }
        return result;
    }

    private AuthRole role(IdpContext idp, Map<String, Object> attributes) {
        List<String> values = mappedValues(idp, attributes,
                "roleAttribute", DEFAULT_ROLE_ATTRIBUTE);
        if (values.stream().anyMatch(value -> matches(value, idp.configText("adminRoleValues")))) {
            return AuthRole.admin;
        }
        if (values.stream().anyMatch(value -> matches(
                value, firstText(idp.configText("teacherRoleValues"), DEFAULT_TEACHER_ROLES)))) {
            return AuthRole.teacher;
        }
        return AuthRole.student;
    }

    private String mappedText(
            IdpContext idp, Map<String, Object> attributes, String configKey, String defaults) {
        List<String> values = mappedValues(idp, attributes, configKey, defaults);
        return values.isEmpty() ? null : values.get(0);
    }

    private List<String> mappedValues(
            IdpContext idp, Map<String, Object> attributes, String configKey, String defaults) {
        List<String> values = new ArrayList<>();
        String names = firstText(idp.configText(configKey), defaults);
        if (names == null) {
            return values;
        }
        for (String name : names.split(",")) {
            Object raw = attributes.get(name.strip());
            if (raw instanceof Collection<?> collection) {
                for (Object item : collection) {
                    String text = clean(String.valueOf(item));
                    if (text != null) {
                        values.add(text);
                    }
                }
            } else if (raw != null) {
                String text = clean(String.valueOf(raw));
                if (text != null) {
                    values.add(text);
                }
            }
        }
        return values;
    }

    private boolean matches(String value, String configured) {
        if (value == null || configured == null) {
            return false;
        }
        String normalized = value.toLowerCase(Locale.ROOT);
        for (String candidate : configured.split(",")) {
            String token = candidate.trim().toLowerCase(Locale.ROOT);
            if (!token.isEmpty() && normalized.contains(token)) {
                return true;
            }
        }
        return false;
    }

    private PublicKey publicKey(IdpContext idp) {
        String certificatePem = idp.configText("certificate");
        if (certificatePem != null) {
            try {
                byte[] der = Base64.getMimeDecoder().decode(stripPem(certificatePem));
                X509Certificate certificate = (X509Certificate) CertificateFactory
                        .getInstance("X.509")
                        .generateCertificate(new ByteArrayInputStream(der));
                certificate.checkValidity();
                return certificate.getPublicKey();
            } catch (Exception exception) {
                throw unauthorized("SAML IdP 证书无效或已过期。");
            }
        }
        String publicKeyBase64 = idp.configText("publicKey");
        if (publicKeyBase64 != null) {
            try {
                byte[] der = Base64.getMimeDecoder().decode(stripPem(publicKeyBase64));
                return java.security.KeyFactory.getInstance("RSA")
                        .generatePublic(new java.security.spec.X509EncodedKeySpec(der));
            } catch (Exception exception) {
                throw unauthorized("SAML IdP 公钥无效。");
            }
        }
        throw new ApiException(org.springframework.http.HttpStatus.BAD_REQUEST,
                "SAML 身份源未配置 IdP 证书或公钥。");
    }

    private String stripPem(String value) {
        return value.replace("-----BEGIN CERTIFICATE-----", "")
                .replace("-----END CERTIFICATE-----", "")
                .replace("-----BEGIN PUBLIC KEY-----", "")
                .replace("-----END PUBLIC KEY-----", "");
    }

    private Element singleSignature(Element signed) {
        List<Element> signatures = children(signed, DSIG, "Signature");
        if (signatures.isEmpty()) {
            return null;
        }
        if (signatures.size() > 1) {
            throw unauthorized("SAML 元素包含多个签名。");
        }
        return signatures.get(0);
    }

    private void validateSignature(Element signed, Element signatureElement, PublicKey publicKey) {
        try {
            XMLSignatureFactory factory = XMLSignatureFactory.getInstance("DOM");
            DOMValidateContext context = new DOMValidateContext(publicKey, signatureElement);
            registerIds(context, signed.getOwnerDocument());

            XMLSignature signature = factory.unmarshalXMLSignature(context);
            SignedInfo signedInfo = signature.getSignedInfo();
            if (signedInfo.getReferences().size() != 1) {
                throw unauthorized("SAML 签名引用数量不合法。");
            }
            Reference reference = (Reference) signedInfo.getReferences().get(0);
            String id = attribute(signed, "ID");
            if (id == null || !("#" + id).equals(reference.getURI())) {
                throw unauthorized("SAML 签名未覆盖当前断言/响应。");
            }
            if (!allowedSignatureAlgorithm(signedInfo.getSignatureMethod().getAlgorithm())
                    || !allowedCanonicalization(
                    signedInfo.getCanonicalizationMethod().getAlgorithm())
                    || !allowedDigest(reference.getDigestMethod().getAlgorithm())) {
                throw unauthorized("SAML 签名算法不在允许范围内。");
            }

            boolean enveloped = false;
            for (Object transformObject : reference.getTransforms()) {
                Transform transform = (Transform) transformObject;
                String algorithm = transform.getAlgorithm();
                if (Transform.ENVELOPED.equals(algorithm)) {
                    enveloped = true;
                } else if (!allowedCanonicalization(algorithm)) {
                    throw unauthorized("SAML 签名包含不允许的转换。");
                }
            }
            if (!enveloped) {
                throw unauthorized("SAML 签名缺少 Enveloped 转换。");
            }
            if (!signature.validate(context)) {
                throw unauthorized("SAML 签名校验失败。");
            }
        } catch (ApiException exception) {
            throw exception;
        } catch (Exception exception) {
            throw unauthorized("SAML 签名校验失败。");
        }
    }

    private void registerIds(DOMValidateContext context, Document document) {
        Map<String, Element> ids = new HashMap<>();
        collectIds(document.getDocumentElement(), ids);
        for (Map.Entry<String, Element> entry : ids.entrySet()) {
            context.setIdAttributeNS(entry.getValue(), null, "ID");
        }
    }

    private void collectIds(Element element, Map<String, Element> ids) {
        String id = attribute(element, "ID");
        if (id != null) {
            if (ids.putIfAbsent(id, element) != null) {
                throw unauthorized("SAML 响应包含重复的 ID。");
            }
        }
        NodeList nodes = element.getChildNodes();
        for (int i = 0; i < nodes.getLength(); i++) {
            Node node = nodes.item(i);
            if (node instanceof Element child) {
                collectIds(child, ids);
            }
        }
    }

    private boolean allowedSignatureAlgorithm(String algorithm) {
        return SignatureMethod.RSA_SHA256.equals(algorithm)
                || SignatureMethod.RSA_SHA384.equals(algorithm)
                || SignatureMethod.RSA_SHA512.equals(algorithm);
    }

    private boolean allowedDigest(String algorithm) {
        return DigestMethod.SHA256.equals(algorithm)
                || DigestMethod.SHA384.equals(algorithm)
                || DigestMethod.SHA512.equals(algorithm);
    }

    private boolean allowedCanonicalization(String algorithm) {
        return CanonicalizationMethod.EXCLUSIVE.equals(algorithm)
                || CanonicalizationMethod.INCLUSIVE.equals(algorithm);
    }

    private Document parseResponse(String responseText) {
        if (responseText.length() > MAX_RESPONSE_LENGTH) {
            throw unauthorized("SAMLResponse 过大。");
        }
        String normalized = responseText.replaceAll("\\s+", "");
        byte[] xml;
        try {
            xml = Base64.getDecoder().decode(normalized);
        } catch (IllegalArgumentException exception) {
            throw unauthorized("SAMLResponse 不是有效的 Base64。");
        }
        try {
            return secureDocumentBuilder().parse(new InputSource(new ByteArrayInputStream(xml)));
        } catch (Exception exception) {
            throw unauthorized("SAMLResponse XML 解析失败。");
        }
    }

    private DocumentBuilder secureDocumentBuilder() throws Exception {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(true);
        factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
        factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
        factory.setFeature(
                "http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
        factory.setXIncludeAware(false);
        factory.setExpandEntityReferences(false);
        try {
            factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
            factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
        } catch (IllegalArgumentException ignored) {
            // 部分 JAXP 实现不支持该属性，禁用 DTD 的特性仍然有效。
        }
        return factory.newDocumentBuilder();
    }

    private String requestId(IdpContext idp, String state) {
        return "_" + sha256Hex(idp.organizationId() + "|" + idp.idpId() + "|" + state)
                .substring(0, 40);
    }

    private String deflateAndEncode(String value) {
        Deflater deflater = new Deflater(Deflater.DEFAULT_COMPRESSION, true);
        try {
            deflater.setInput(value.getBytes(StandardCharsets.UTF_8));
            deflater.finish();
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            byte[] buffer = new byte[1024];
            while (!deflater.finished()) {
                int length = deflater.deflate(buffer);
                output.write(buffer, 0, length);
            }
            return Base64.getEncoder().encodeToString(output.toByteArray());
        } finally {
            deflater.end();
        }
    }

    private String appendQuery(String base, String name, String value) {
        return base + (base.contains("?") ? "&" : "?")
                + name + "=" + URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    private String sha256Hex(String value) {
        try {
            byte[] digest = java.security.MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(digest.length * 2);
            for (byte b : digest) {
                hex.append(String.format("%02x", b));
            }
            return hex.toString();
        } catch (Exception exception) {
            throw new IllegalStateException("SHA-256 不可用", exception);
        }
    }

    private List<Element> children(Element parent, String namespace, String localName) {
        List<Element> result = new ArrayList<>();
        if (parent == null) {
            return result;
        }
        NodeList nodes = parent.getChildNodes();
        for (int i = 0; i < nodes.getLength(); i++) {
            Node node = nodes.item(i);
            if (node instanceof Element element
                    && namespace.equals(element.getNamespaceURI())
                    && localName.equals(element.getLocalName())) {
                result.add(element);
            }
        }
        return result;
    }

    private Element child(Element parent, String namespace, String localName) {
        List<Element> matches = children(parent, namespace, localName);
        return matches.isEmpty() ? null : matches.get(0);
    }

    private String attribute(Element element, String name) {
        if (element == null || !element.hasAttribute(name)) {
            return null;
        }
        return clean(element.getAttribute(name));
    }

    private String text(Element element) {
        if (element == null) {
            return null;
        }
        return clean(element.getTextContent());
    }

    private String joinNonBlank(String separator, String... values) {
        StringBuilder result = new StringBuilder();
        for (String value : values) {
            if (value == null || value.isBlank()) {
                continue;
            }
            if (!result.isEmpty()) {
                result.append(separator);
            }
            result.append(value.strip());
        }
        return result.isEmpty() ? null : result.toString();
    }

    private String escapeXml(String value) {
        return value.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&apos;");
    }

    private ApiException unauthorized(String message) {
        return new ApiException(org.springframework.http.HttpStatus.UNAUTHORIZED, message);
    }

    private static String requireText(String value, String message) {
        if (value == null || value.isBlank()) {
            throw new ApiException(org.springframework.http.HttpStatus.BAD_REQUEST, message);
        }
        return value.strip();
    }

    private static String firstText(String... values) {
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                return value.strip();
            }
        }
        return null;
    }

    private static String clean(String value) {
        if (value == null) {
            return null;
        }
        String text = value.strip();
        return text.isEmpty() ? null : text;
    }
}