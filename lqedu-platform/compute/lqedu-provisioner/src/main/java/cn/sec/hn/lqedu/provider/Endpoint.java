package cn.sec.hn.lqedu.provider;

/**
 * 仅供 provisioner 内网访问的实例端点，不直接暴露给学生浏览器。
 */
public record Endpoint(String scheme, String host, int port, String basePath) {

    public String baseUrl() {
        return scheme + "://" + host + ":" + port;
    }
}
