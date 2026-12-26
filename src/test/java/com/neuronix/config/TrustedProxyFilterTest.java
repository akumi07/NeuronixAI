package com.neuronix.config;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;

class TrustedProxyFilterTest {

    private final TrustedProxyFilter filter = new TrustedProxyFilter("the-secret");
    private final MockHttpServletResponse response = new MockHttpServletResponse();
    private final MockFilterChain chain = new MockFilterChain();

    @Test
    void theProxyReportsTheAddressOfTheVisitor() throws Exception {
        MockHttpServletRequest request = request("/api/v1/auth/login", "the-secret");
        request.addHeader(TrustedProxyFilter.CLIENT_HEADER, "203.0.113.7");

        filter.doFilter(request, response, chain);

        assertThat(chain.getRequest().getRemoteAddr()).isEqualTo("203.0.113.7");
    }

    @Test
    void nobodyElseReachesTheApi() throws Exception {
        for (String secret : new String[]{null, "", "wrong"}) {
            MockHttpServletResponse rejected = new MockHttpServletResponse();
            filter.doFilter(request("/api/v1/auth/login", secret), rejected, chain);
            assertThat(rejected.getStatus()).isEqualTo(403);
        }
        assertThat(chain.getRequest()).isNull();
    }

    @Test
    void healthAndTheInternalApiNeedNoProxy() throws Exception {
        filter.doFilter(request("/actuator/health", null), response, chain);
        assertThat(chain.getRequest()).isNotNull();

        MockFilterChain internal = new MockFilterChain();
        filter.doFilter(request("/internal/v1/anything", null), response, internal);
        assertThat(internal.getRequest()).isNotNull();
    }

    @Test
    void withoutASecretEverythingStaysAsItWas() throws Exception {
        new TrustedProxyFilter("").doFilter(request("/api/v1/auth/login", null), response, chain);
        assertThat(chain.getRequest().getRemoteAddr()).isEqualTo("10.0.0.1");
    }

    private static MockHttpServletRequest request(String path, String secret) {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", path);
        request.setRemoteAddr("10.0.0.1");
        if (secret != null) {
            request.addHeader(TrustedProxyFilter.SECRET_HEADER, secret);
        }
        return request;
    }
}
