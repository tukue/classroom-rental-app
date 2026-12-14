package com.classroombooking.web;

import java.net.CookieManager;
import java.net.CookiePolicy;
import java.net.http.HttpClient;
import java.util.Map;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.web.client.DefaultResponseErrorHandler;
import org.springframework.web.client.RestTemplate;
import org.springframework.http.client.ClientHttpResponse;

/** Real cookie/session login for isolated HTTP-to-database tests. */
final class SessionTestClient {
    private SessionTestClient() { }

    static RestTemplate login(String base, String username, String password) {
        CookieManager cookies = new CookieManager(null, CookiePolicy.ACCEPT_ALL);
        RestTemplate http = new RestTemplate(new JdkClientHttpRequestFactory(HttpClient.newBuilder()
                .cookieHandler(cookies).followRedirects(HttpClient.Redirect.NEVER).build()));
        http.setErrorHandler(new DefaultResponseErrorHandler() {
            @Override
            public boolean hasError(ClientHttpResponse response) { return false; }
        });
        Map<?, ?> token = http.getForObject(base + "/api/auth/csrf", Map.class);
        LinkedMultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("username", username);
        form.add("password", password);
        form.add(token.get("parameterName").toString(), token.get("token").toString());
        var response = http.postForEntity(base + "/login", form, String.class);
        if (response.getStatusCode().value() != 302 || !"/".equals(response.getHeaders().getLocation().getPath())) {
            throw new AssertionError("Test account could not log in");
        }
        Map<?, ?> fresh = http.getForObject(base + "/api/auth/csrf", Map.class);
        http.getInterceptors().add((request, body, execution) -> {
            request.getHeaders().set(fresh.get("headerName").toString(), fresh.get("token").toString());
            return execution.execute(request, body);
        });
        return http;
    }
}
