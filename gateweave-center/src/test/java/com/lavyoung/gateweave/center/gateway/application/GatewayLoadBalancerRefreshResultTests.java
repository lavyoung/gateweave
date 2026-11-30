package com.lavyoung.gateweave.center.gateway.application;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class GatewayLoadBalancerRefreshResultTests {

    @Test
    void shouldNormalizeGatewayGroupId() {
        // When
        GatewayLoadBalancerRefreshResult result = new GatewayLoadBalancerRefreshResult(" default ", 2, true);

        // Then
        assertThat(result.gatewayGroupId()).isEqualTo("default");
        assertThat(result.onlineNodeCount()).isEqualTo(2);
        assertThat(result.changed()).isTrue();
    }

    @Test
    void shouldRejectMissingOrBlankGatewayGroupId() {
        // When & Then
        assertThatThrownBy(() -> new GatewayLoadBalancerRefreshResult(null, 1, true)).isInstanceOf(
                NullPointerException.class).hasMessage("gatewayGroupId must not be null");
        assertThatThrownBy(() -> new GatewayLoadBalancerRefreshResult("   ", 1, true)).isInstanceOf(
                IllegalArgumentException.class).hasMessage("gatewayGroupId must not be blank");
    }

    @Test
    void shouldRejectNonPositiveOnlineNodeCount() {
        // When & Then
        assertThatThrownBy(() -> new GatewayLoadBalancerRefreshResult("default", 0, true)).isInstanceOf(
                IllegalArgumentException.class).hasMessage("onlineNodeCount must be greater than zero");
        assertThatThrownBy(() -> new GatewayLoadBalancerRefreshResult("default", -1, true)).isInstanceOf(
                IllegalArgumentException.class).hasMessage("onlineNodeCount must be greater than zero");
    }
}
