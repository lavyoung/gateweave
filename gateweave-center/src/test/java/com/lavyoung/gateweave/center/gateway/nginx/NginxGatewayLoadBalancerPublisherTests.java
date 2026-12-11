package com.lavyoung.gateweave.center.gateway.nginx;

import com.lavyoung.gateweave.center.gateway.domain.GatewayNode;
import com.lavyoung.gateweave.center.gateway.domain.GatewayNodeRegistration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class NginxGatewayLoadBalancerPublisherTests {

    private static final String GATEWAY_GROUP_ID = "default";

    @TempDir
    private Path tempDirectory;

    @Mock
    private NginxCommandExecutor commandExecutor;

    private Path configurationPath;
    private NginxUpstreamConfigurationRenderer renderer;
    private NginxGatewayLoadBalancerPublisher publisher;

    @BeforeEach
    void setUp() {
        this.configurationPath = this.tempDirectory.resolve("gateway-upstream.conf");
        this.renderer = new NginxUpstreamConfigurationRenderer();
        this.publisher = new NginxGatewayLoadBalancerPublisher(GATEWAY_GROUP_ID, this.configurationPath,
                this.renderer, this.commandExecutor);
    }

    @Test
    void shouldReplaceValidateAndReloadChangedConfiguration() throws IOException {
        // Given
        List<GatewayNode> nodes = List.of(node("node-1", "http://127.0.0.1:8081"));

        // When
        boolean changed = this.publisher.publish(GATEWAY_GROUP_ID, nodes);

        // Then
        assertThat(changed).isTrue();
        assertThat(Files.readString(this.configurationPath)).isEqualTo(this.renderer.render(nodes));
        InOrder commandOrder = inOrder(this.commandExecutor);
        commandOrder.verify(this.commandExecutor).validateConfiguration();
        commandOrder.verify(this.commandExecutor).reload();
    }

    @Test
    void shouldSkipCommandsWhenConfigurationHasNotChanged() throws IOException {
        // Given
        List<GatewayNode> nodes = List.of(node("node-1", "http://127.0.0.1:8081"));
        Files.writeString(this.configurationPath, this.renderer.render(nodes));

        // When
        boolean changed = this.publisher.publish(GATEWAY_GROUP_ID, nodes);

        // Then
        assertThat(changed).isFalse();
        verifyNoInteractions(this.commandExecutor);
    }

    @Test
    void shouldRestorePreviousConfigurationWhenValidationFails() throws IOException {
        // Given
        String previousConfiguration = "upstream previous {}\n";
        Files.writeString(this.configurationPath, previousConfiguration);
        IllegalStateException validationFailure = new IllegalStateException("invalid configuration");
        doThrow(validationFailure).when(this.commandExecutor).validateConfiguration();

        // When & Then
        assertThatThrownBy(() -> this.publisher.publish(GATEWAY_GROUP_ID,
                List.of(node("node-1", "http://127.0.0.1:8081"))))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Nginx configuration validation failed for gateway group default")
                .hasCause(validationFailure);
        assertThat(Files.readString(this.configurationPath)).isEqualTo(previousConfiguration);
        verify(this.commandExecutor).validateConfiguration();
        verify(this.commandExecutor, never()).reload();
    }

    @Test
    void shouldRemoveCandidateWhenFirstConfigurationFailsValidation() {
        // Given
        doThrow(new IllegalStateException("invalid configuration"))
                .when(this.commandExecutor).validateConfiguration();

        // When & Then
        assertThatThrownBy(() -> this.publisher.publish(GATEWAY_GROUP_ID,
                List.of(node("node-1", "http://127.0.0.1:8081"))))
                .isInstanceOf(IllegalStateException.class);
        assertThat(this.configurationPath).doesNotExist();
        verify(this.commandExecutor, never()).reload();
    }

    @Test
    void shouldRestoreValidateAndReloadPreviousConfigurationWhenReloadFails() throws IOException {
        // Given
        String previousConfiguration = "upstream previous {}\n";
        Files.writeString(this.configurationPath, previousConfiguration);
        IllegalStateException reloadFailure = new IllegalStateException("reload failed");
        doThrow(reloadFailure).doNothing().when(this.commandExecutor).reload();

        // When & Then
        assertThatThrownBy(() -> this.publisher.publish(GATEWAY_GROUP_ID,
                List.of(node("node-1", "http://127.0.0.1:8081"))))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Nginx configuration reload failed for gateway group default")
                .hasCause(reloadFailure);
        assertThat(Files.readString(this.configurationPath)).isEqualTo(previousConfiguration);
        InOrder commandOrder = inOrder(this.commandExecutor);
        commandOrder.verify(this.commandExecutor).validateConfiguration();
        commandOrder.verify(this.commandExecutor).reload();
        commandOrder.verify(this.commandExecutor).validateConfiguration();
        commandOrder.verify(this.commandExecutor).reload();
    }

    @Test
    void shouldRejectUnmanagedOrMissingGatewayGroupBeforePublishing() {
        // When & Then
        assertThatThrownBy(() -> this.publisher.publish("another-group",
                List.of(node("node-1", "http://127.0.0.1:8081"))))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("gatewayGroupId is not managed by this Nginx publisher: another-group");
        assertThatThrownBy(() -> this.publisher.publish(null, List.of()))
                .isInstanceOf(NullPointerException.class)
                .hasMessage("gatewayGroupId must not be null");
        assertThatThrownBy(() -> this.publisher.publish("   ", List.of()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("gatewayGroupId must not be blank");
        verifyNoInteractions(this.commandExecutor);
    }

    @Test
    void shouldRejectInvalidConstructorArguments() {
        // When & Then
        assertThatThrownBy(() -> new NginxGatewayLoadBalancerPublisher(" ", this.configurationPath,
                this.renderer, this.commandExecutor))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("managedGatewayGroupId must not be blank");
        assertThatThrownBy(() -> new NginxGatewayLoadBalancerPublisher(GATEWAY_GROUP_ID, null,
                this.renderer, this.commandExecutor))
                .isInstanceOf(NullPointerException.class)
                .hasMessage("configurationPath must not be null");
        assertThatThrownBy(() -> new NginxGatewayLoadBalancerPublisher(GATEWAY_GROUP_ID, this.configurationPath,
                null, this.commandExecutor))
                .isInstanceOf(NullPointerException.class)
                .hasMessage("renderer must not be null");
        assertThatThrownBy(() -> new NginxGatewayLoadBalancerPublisher(GATEWAY_GROUP_ID, this.configurationPath,
                this.renderer, null))
                .isInstanceOf(NullPointerException.class)
                .hasMessage("commandExecutor must not be null");
    }

    private static GatewayNode node(String nodeId, String address) {
        GatewayNodeRegistration registration =
                new GatewayNodeRegistration(nodeId, GATEWAY_GROUP_ID, nodeId, URI.create(address));
        return GatewayNode.registered(registration, Instant.parse("2026-12-10T00:00:00Z"));
    }
}
