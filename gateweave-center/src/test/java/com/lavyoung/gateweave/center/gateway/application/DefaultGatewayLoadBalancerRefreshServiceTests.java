package com.lavyoung.gateweave.center.gateway.application;

import com.lavyoung.gateweave.center.gateway.application.service.DefaultGatewayLoadBalancerRefreshService;
import com.lavyoung.gateweave.center.gateway.domain.GatewayNode;
import com.lavyoung.gateweave.center.gateway.domain.GatewayNodeRegistration;
import com.lavyoung.gateweave.center.shared.exception.BusinessException;
import com.lavyoung.gateweave.contract.error.GatewayResponseCode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.net.URI;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DefaultGatewayLoadBalancerRefreshServiceTests {

    @Mock
    private GatewayNodeQueryRepository gatewayNodeQueryRepository;

    @Mock
    private GatewayLoadBalancerPublisher loadBalancerPublisher;

    private DefaultGatewayLoadBalancerRefreshService service;

    @BeforeEach
    void setUp() {
        this.service = new DefaultGatewayLoadBalancerRefreshService(this.gatewayNodeQueryRepository,
                this.loadBalancerPublisher);
    }

    @Test
    void shouldPublishImmutableOnlineNodeSnapshot() {
        // Given
        GatewayNode firstNode = node("node-1", "http://127.0.0.1:8081");
        GatewayNode secondNode = node("node-2", "http://127.0.0.1:8082");
        List<GatewayNode> queriedNodes = new ArrayList<>(List.of(firstNode, secondNode));
        when(this.gatewayNodeQueryRepository.findOnlineByGatewayGroupId("default")).thenReturn(queriedNodes);
        when(this.loadBalancerPublisher.publish("default", List.of(firstNode, secondNode))).thenReturn(true);

        // When
        GatewayLoadBalancerRefreshResult result = this.service.refresh(" default ");

        // Then
        assertThat(result).isEqualTo(new GatewayLoadBalancerRefreshResult("default", 2, true));
        ArgumentCaptor<List<GatewayNode>> nodesCaptor = ArgumentCaptor.captor();
        verify(this.loadBalancerPublisher).publish(org.mockito.ArgumentMatchers.eq("default"), nodesCaptor.capture());
        assertThat(nodesCaptor.getValue()).containsExactly(firstNode, secondNode);
        assertThatThrownBy(() -> nodesCaptor.getValue().add(firstNode))
                .isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void shouldReportUnchangedConfigurationWithoutLosingNodeCount() {
        // Given
        GatewayNode node = node("node-1", "http://127.0.0.1:8081");
        when(this.gatewayNodeQueryRepository.findOnlineByGatewayGroupId("default")).thenReturn(List.of(node));
        when(this.loadBalancerPublisher.publish("default", List.of(node))).thenReturn(false);

        // When
        GatewayLoadBalancerRefreshResult result = this.service.refresh("default");

        // Then
        assertThat(result.gatewayGroupId()).isEqualTo("default");
        assertThat(result.onlineNodeCount()).isEqualTo(1);
        assertThat(result.changed()).isFalse();
    }

    @Test
    void shouldRejectGatewayGroupWithoutOnlineNodes() {
        // Given
        when(this.gatewayNodeQueryRepository.findOnlineByGatewayGroupId("default")).thenReturn(List.of());

        // When & Then
        assertThatThrownBy(() -> this.service.refresh("default")).isInstanceOfSatisfying(BusinessException.class,
                exception -> {
                    assertThat(exception.responseCode())
                            .isEqualTo(GatewayResponseCode.GATEWAY_GROUP_HAS_NO_ONLINE_NODE);
                    assertThat(exception.arguments()).containsExactly("default");
                });
        verify(this.loadBalancerPublisher, never()).publish(org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.anyList());
    }

    @Test
    void shouldRejectMissingOrBlankGatewayGroupIdBeforeQueryingNodes() {
        // When & Then
        assertThatThrownBy(() -> this.service.refresh(null)).isInstanceOf(NullPointerException.class)
                .hasMessage("gatewayGroupId must not be null");
        assertThatThrownBy(() -> this.service.refresh("   ")).isInstanceOf(IllegalArgumentException.class)
                .hasMessage("gatewayGroupId must not be blank");
        verifyNoInteractions(this.gatewayNodeQueryRepository, this.loadBalancerPublisher);
    }

    @Test
    void shouldRejectMissingDependencies() {
        // When & Then
        assertThatThrownBy(() -> new DefaultGatewayLoadBalancerRefreshService(null, this.loadBalancerPublisher))
                .isInstanceOf(NullPointerException.class)
                .hasMessage("gatewayNodeQueryRepository must not be null");
        assertThatThrownBy(() -> new DefaultGatewayLoadBalancerRefreshService(this.gatewayNodeQueryRepository, null))
                .isInstanceOf(NullPointerException.class)
                .hasMessage("loadBalancerPublisher must not be null");
    }

    private static GatewayNode node(String nodeId, String address) {
        GatewayNodeRegistration registration =
                new GatewayNodeRegistration(nodeId, "default", nodeId, URI.create(address));
        return GatewayNode.registered(registration, Instant.parse("2026-11-23T00:00:00Z"));
    }
}
