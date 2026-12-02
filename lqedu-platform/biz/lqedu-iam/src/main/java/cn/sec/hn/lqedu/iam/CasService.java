package cn.sec.hn.lqedu.iam;

import cn.sec.hn.lqedu.common.dto.AuthRole;
import cn.sec.hn.lqedu.common.error.ApiException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import java.io.StringReader;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

import org.xml.sax.InputSource;

/**
 * CAS 2.0/3.0 登录适配器。
 *
 * <p>CAS 不是 OAuth：授权地址只携带 service，回调使用 ticket 到
 * {@code /serviceValidate} 换取用户与属性，不复用 OIDC 的 nonce/PKCE 逻辑。</p>
 */
@Service
public class CasService implements IdpAuthenticator {

    private static final Logger log = LoggerFactory.getLogger(CasService.class);
    private static final String PROVIDER = "cas";
    private static final String DEFAULT_LOGIN_PATH = "/login";
    private static final String DEFAULT_VALIDATE_PATH = "/serviceValidate";
    private static final String DEFAULT_TEACHER_ROLES = "teacher,staff,faculty,instructor";

    private final RestClient restClient;

    public CasService(RestClient.Builder restClientBuilder) {
        this.restClient = restClientBuilder.build();
    }

    @Override
    public String type() {
        return "CAS";
    }

    @Override
    public String authorizationUrl(IdpContext idp, String redirectUri, String state) {
        String loginUrl = configuredUrl(idp, "loginUrl", DEFAULT_LOGIN_PATH);
        String service = serviceUrl(redirectUri, state);
        return appendQuery(loginUrl, "service", service);
    }

    @Override
    public AuthenticatedIdentity authenticate(IdpContext idp, String code, String redirectUri) {
        return authenticate(idp, code, redirectUri, null);
    }

    @Override
    public AuthenticatedIdentity authenticate(IdpContext idp, String code, String redirectUri, String state) {
        String ticket = requireText(code, "CAS ticket 不能为空。");
        String service = serviceUrl(redirectUri, state);
        String validateUrl = configuredUrl(idp, "validateUrl", DEFAULT_VALIDATE_PATH);
        String requestUrl = appendQuery(validateUrl, "service", service);
        requestUrl = appendQuery(requestUrl, "ticket", ticket);

        String response;
        try {
            response = restClient.get()
                    .uri(URI.create(requestUrl))
                    .retrieve()
                    .body(String.class);
        } catch (RestClientResponseException exception) {
            log.warn("CAS ticket validation failed with HTTP {}", exception.getStatusCode().value());
            throw new ApiException(HttpStatus.BAD_GATEWAY, "CAS 票据校验失败，请稍后重试。");
        } catch (RestClientException exception) {
            log.warn("CAS ticket validation service unavailable", exception);
            throw new ApiException(HttpStatus.BAD_GATEWAY, "CAS 票据校验服务连接失败，请稍后重试。");
        }

        CasProfile profile = parseProfile(response);
        Map<String, String> attributes = profile.attributes();
        String displayName = firstAttribute(attributes, "displayName", "cn", "name", "username");
        String employeeNo = firstAttribute(attributes, "employeeNumber", "employeeNo", "uid");
        String email = firstAttribute(attributes, "mail", "email");
        String mobile = firstAttribute(attributes, "mobile", "telephoneNumber", "phone");
        String avatarUrl = firstAttribute(attributes, "avatar", "avatarUrl");
        String schoolName = firstAttribute(attributes, "school", "organization", "o");
        String collegeName = firstAttribute(attributes, "department", "college", "ou");
        String majorName = firstAttribute(attributes, "major");
        String identityNumber = firstAttribute(attributes, "idNumber", "identityNumber");
        String departmentInfo = joinNonBlank(" / ", schoolName, collegeName, majorName);

        Map<String, Object> rawProfile = new LinkedHashMap<>();
        rawProfile.put("user", profile.subject());
        rawProfile.put("attributes", attributes);

        return new AuthenticatedIdentity(
                PROVIDER,
                profile.subject(),
                profile.subject(),
                null,
                null,
                idp.organizationCode(),
                employeeNo,
                firstText(employeeNo, profile.subject()),
                firstText(displayName, profile.subject()),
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
                "CAS",
                rawProfile
        );
    }

    private CasProfile parseProfile(String response) {
        if (response == null || response.isBlank()) {
            throw new ApiException(HttpStatus.BAD_GATEWAY, "CAS 票据校验返回空响应。");
        }
        try {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setNamespaceAware(true);
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
            factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
            factory.setXIncludeAware(false);
            factory.setExpandEntityReferences(false);

            Document document = factory.newDocumentBuilder()
                    .parse(new InputSource(new StringReader(response)));
            Element root = document.getDocumentElement();

            Element success = directChild(root, "authenticationSuccess");
            if (success == null) {
                Element failure = directChild(root, "authenticationFailure");
                if (failure != null) {
                    String code = clean(failure.getAttribute("code"));
                    log.info("CAS ticket rejected by server, code={}", code);
                }
                throw new ApiException(HttpStatus.UNAUTHORIZED, "CAS 票据校验失败。");
            }

            String subject = textOf(directChild(success, "user"));
            if (subject == null) {
                subject = textOf(findFirst(success, "user"));
            }
            if (subject == null) {
                throw new ApiException(HttpStatus.BAD_GATEWAY, "CAS 票据校验未返回用户标识。");
            }

            Map<String, String> attributes = new LinkedHashMap<>();
            Element attributesElement = directChild(success, "attributes");
            if (attributesElement != null) {
                NodeList children = attributesElement.getChildNodes();
                for (int i = 0; i < children.getLength(); i++) {
                    Node node = children.item(i);
                    if (node.getNodeType() != Node.ELEMENT_NODE) {
                        continue;
                    }
                    Element element = (Element) node;
                    String name = clean(element.getAttribute("name"));
                    if (name == null) {
                        name = localName(element);
                    }
                    String value = clean(element.getAttribute("value"));
                    if (value == null) {
                        value = clean(element.getTextContent());
                    }
                    if (name != null && value != null) {
                        attributes.put(name, value);
                    }
                }
            }
            return new CasProfile(subject, attributes);
        } catch (ApiException exception) {
            throw exception;
        } catch (Exception exception) {
            log.warn("CAS validation response is not valid XML", exception);
            throw new ApiException(HttpStatus.BAD_GATEWAY, "CAS 票据校验响应无法解析。");
        }
    }

    private AuthRole role(IdpContext idp, Map<String, String> attributes) {
        String roleAttribute = idp.configText("roleAttribute");
        String value = roleAttribute == null ? null : attributes.get(roleAttribute);
        if (value == null) {
            value = firstAttribute(attributes, "role", "roles");
        }
        if (matches(value, idp.configText("adminRoleValues"))) {
            return AuthRole.admin;
        }
        if (matches(value, firstText(idp.configText("teacherRoleValues"), DEFAULT_TEACHER_ROLES))) {
            return AuthRole.teacher;
        }
        return AuthRole.student;
    }

    private boolean matches(String value, String configured) {
        if (value == null || configured == null) {
            return false;
        }
        String normalized = value.toLowerCase();
        for (String candidate : configured.split(",")) {
            String token = candidate.trim().toLowerCase();
            if (!token.isEmpty() && normalized.contains(token)) {
                return true;
            }
        }
        return false;
    }

    private String configuredUrl(IdpContext idp, String key, String defaultPath) {
        String configured = idp.configText(key);
        if (configured != null) {
            return configured;
        }
        String endpoint = requireText(idp.endpoint(), "CAS 身份源未配置服务地址。");
        String base = endpoint.endsWith("/")
                ? endpoint.substring(0, endpoint.length() - 1)
                : endpoint;
        return base.endsWith(defaultPath) ? base : base + defaultPath;
    }

    private String appendQuery(String base, String name, String value) {
        return base + (base.contains("?") ? "&" : "?")
                + name + "=" + URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    private String serviceUrl(String redirectUri, String state) {
        String service = requireText(redirectUri, "CAS 登录回调地址未配置。");
        String normalizedState = clean(state);
        if (normalizedState == null || service.contains("state=")) {
            return service;
        }
        return service + (service.contains("?") ? "&" : "?")
                + "state=" + normalizedState;
    }

    private Element directChild(Element parent, String name) {
        if (parent == null) {
            return null;
        }
        NodeList children = parent.getChildNodes();
        for (int i = 0; i < children.getLength(); i++) {
            Node node = children.item(i);
            if (node.getNodeType() == Node.ELEMENT_NODE && name.equals(localName((Element) node))) {
                return (Element) node;
            }
        }
        return null;
    }

    private Element findFirst(Element parent, String name) {
        if (parent == null) {
            return null;
        }
        NodeList children = parent.getChildNodes();
        for (int i = 0; i < children.getLength(); i++) {
            Node node = children.item(i);
            if (node.getNodeType() != Node.ELEMENT_NODE) {
                continue;
            }
            Element element = (Element) node;
            if (name.equals(localName(element))) {
                return element;
            }
            Element nested = findFirst(element, name);
            if (nested != null) {
                return nested;
            }
        }
        return null;
    }

    private String localName(Element element) {
        String local = element.getLocalName();
        return local == null ? element.getNodeName() : local;
    }

    private String textOf(Element element) {
        return element == null ? null : clean(element.getTextContent());
    }

    private String firstAttribute(Map<String, String> attributes, String... names) {
        for (String name : names) {
            String value = attributes.get(name);
            if (value != null) {
                return value;
            }
        }
        return null;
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

    private static String requireText(String value, String message) {
        if (value == null || value.isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, message);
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

    private record CasProfile(String subject, Map<String, String> attributes) {
    }
}