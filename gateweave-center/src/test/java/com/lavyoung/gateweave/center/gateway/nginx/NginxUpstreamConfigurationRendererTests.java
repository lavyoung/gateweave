package com.lavyoung.gateweave.center.gateway.nginx;

import com.lavyoung.gateweave.center.gateway.domain.GatewayNode;
import com.lavyoung.gateweave.center.gateway.domain.GatewayNodeRegistration;
import org.junit.jupiter.api.Test;

import java.net.URI;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class NginxUpstreamConfigurationRendererTests {

    private final NginxUpstreamConfigurationRenderer renderer = new NginxUpstreamConfigurationRenderer();

    @Test
    void shouldRenderNodesInProvidedOrder() {
        // Given
        List<GatewayNode> nodes = List.of(node("node-2", "http://192.168.3.102:8080"),
                node("node-1", "http://192.168.3.101:8080"));

        // When
        String configuration = this.renderer.render(nodes);

        // Then
        assertThat(configuration).isEqualTo("""
                upstream gateway_nodes {
                    least_conn;

                    server 192.168.3.102:8080 max_fails=2 fail_timeout=10s;
                    server 192.168.3.101:8080 max_fails=2 fail_timeout=10s;

                    keepalive 16;
                }
                """);
    }

    @Test
    void shouldUseDefaultHttpPortAndSupportRootPath() {
        // When
        String configuration = this.renderer.render(List.of(node("node-1", "http://gateway-node-1/")));

        // Then
        assertThat(configuration).contains("server gateway-node-1:80 max_fails=2 fail_timeout=10s;");
    }

    @Test
    void shouldRenderBracketedIpv6Address() {
        // When
        String configuration = this.renderer.render(List.of(node("node-1", "http://[2001:db8::1]:8080")));

        // Then
        assertThat(configuration).contains("server [2001:db8::1]:8080 max_fails=2 fail_timeout=10s;");
    }

    @Test
    void shouldRejectMissingOrEmptyNodeCollection() {
        // When & Then
        assertThatThrownBy(() -> this.renderer.render(null)).isInstanceOf(NullPointerException.class)
                .hasMessage("onlineNodes must not be null");
        assertThatThrownBy(() -> this.renderer.render(List.of())).isInstanceOf(IllegalArgumentException.class)
                .hasMessage("onlineNodes must not be empty");
    }

    @Test
    void shouldRejectNullNodeElement() {
        // Given
        List<GatewayNode> nodes = new ArrayList<>();
        nodes.add(null);

        // When & Then
        assertThatThrownBy(() -> this.renderer.render(nodes)).isInstanceOf(NullPointerException.class);
    }

    @Test
    void shouldRejectHttpsEndpoint() {
        // When & Then
        assertThatThrownBy(() -> this.renderer.render(List.of(node("node-1", "https://gateway-node-1:8443"))))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("gateway node must advertise an HTTP endpoint: node-1");
    }

    @Test
    void shouldRejectEndpointWithBusinessPath() {
        // When & Then
        assertThatThrownBy(() -> this.renderer.render(List.of(node("node-1", "http://gateway-node-1:8080/api"))))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("gateway node endpoint must not contain a path: node-1");
    }

    @Test
    void shouldRejectZeroPort() {
        // When & Then
        assertThatThrownBy(() -> this.renderer.render(List.of(node("node-1", "http://gateway-node-1:0"))))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("gateway node endpoint port must be greater than zero: node-1");
    }

    private static GatewayNode node(String nodeId, String address) {
        GatewayNodeRegistration registration =
                new GatewayNodeRegistration(nodeId, "default", nodeId, URI.create(address));
        return GatewayNode.registered(registration, Instant.parse("2026-12-10T00:00:00Z"));
    }
}
