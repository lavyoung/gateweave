package com.lavyoung.gateweave.center.gateway.web;

import com.lavyoung.gateweave.center.gateway.application.GatewayLoadBalancerRefreshResult;
import com.lavyoung.gateweave.center.gateway.application.RefreshGatewayLoadBalancerUseCase;
import com.lavyoung.gateweave.center.gateway.web.response.GatewayLoadBalancerRefreshResponse;
import com.lavyoung.gateweave.center.web.LocalizedResultFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(GatewayLoadBalancerRefreshController.class)
@MockBean(RefreshGatewayLoadBalancerUseCase.class)
@Import(LocalizedResultFactory.class)
@TestPropertySource(properties = "gateweave.gateway-load-balancer.nginx.enabled=true")
class GatewayLoadBalancerRefreshControllerTests {

    private final MockMvc mockMvc;
    private final RefreshGatewayLoadBalancerUseCase refreshGatewayLoadBalancerUseCase;
    private final LocalizedResultFactory resultFactory;

    @Autowired
    GatewayLoadBalancerRefreshControllerTests(MockMvc mockMvc,
            RefreshGatewayLoadBalancerUseCase refreshGatewayLoadBalancerUseCase,
            LocalizedResultFactory resultFactory) {
        this.mockMvc = mockMvc;
        this.refreshGatewayLoadBalancerUseCase = refreshGatewayLoadBalancerUseCase;
        this.resultFactory = resultFactory;
    }

    @AfterEach
    void resetUseCase() {
        reset(this.refreshGatewayLoadBalancerUseCase);
    }

    @Test
    void shouldRefreshGatewayGroupAndReturnResult() throws Exception {
        // Given
        GatewayLoadBalancerRefreshResult result = new GatewayLoadBalancerRefreshResult("default", 2, true);
        when(this.refreshGatewayLoadBalancerUseCase.refresh("default")).thenReturn(result);

        // When & Then
        this.mockMvc.perform(post("/api/v1/gateway-groups/default/load-balancer/refresh"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.code").value("SUCCESS"))
                .andExpect(jsonPath("$.data.gatewayGroupId").value("default"))
                .andExpect(jsonPath("$.data.onlineNodeCount").value(2))
                .andExpect(jsonPath("$.data.changed").value(true));
        verify(this.refreshGatewayLoadBalancerUseCase).refresh("default");
    }

    @Test
    void shouldConvertApplicationResultToResponse() {
        // Given
        GatewayLoadBalancerRefreshResult result = new GatewayLoadBalancerRefreshResult("default", 3, false);

        // When
        GatewayLoadBalancerRefreshResponse response = GatewayLoadBalancerRefreshResponse.from(result);

        // Then
        assertThat(response).isEqualTo(new GatewayLoadBalancerRefreshResponse("default", 3, false));
        assertThatThrownBy(() -> GatewayLoadBalancerRefreshResponse.from(null))
                .isInstanceOf(NullPointerException.class)
                .hasMessage("result must not be null");
    }

    @Test
    void shouldRejectMissingDependencies() {
        // When & Then
        assertThatThrownBy(() -> new GatewayLoadBalancerRefreshController(null, this.resultFactory))
                .isInstanceOf(NullPointerException.class)
                .hasMessage("refreshGatewayLoadBalancerUseCase must not be null");
        assertThatThrownBy(() -> new GatewayLoadBalancerRefreshController(
                this.refreshGatewayLoadBalancerUseCase, null))
                .isInstanceOf(NullPointerException.class)
                .hasMessage("resultFactory must not be null");
    }
}
