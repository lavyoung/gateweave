package com.lavyoung.gateweave.center.gateway.nginx;

import com.lavyoung.gateweave.center.gateway.application.GatewayLoadBalancerPublisher;
import com.lavyoung.gateweave.center.gateway.application.GatewayNodeQueryRepository;
import com.lavyoung.gateweave.center.gateway.application.RefreshGatewayLoadBalancerUseCase;
import com.lavyoung.gateweave.center.gateway.application.service.DefaultGatewayLoadBalancerRefreshService;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import java.nio.file.Path;
import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

class NginxLoadBalancerConfigurationTests {

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withUserConfiguration(NginxLoadBalancerConfiguration.class)
            .withBean(GatewayNodeQueryRepository.class, () -> mock(GatewayNodeQueryRepository.class));

    @Test
    void shouldRemainDisabledByDefault() {
        this.contextRunner.run(context -> {
            assertThat(context).doesNotHaveBean(NginxLoadBalancerProperties.class);
            assertThat(context).doesNotHaveBean(NginxCommandExecutor.class);
            assertThat(context).doesNotHaveBean(GatewayLoadBalancerPublisher.class);
            assertThat(context).doesNotHaveBean(RefreshGatewayLoadBalancerUseCase.class);
        });
    }

    @Test
    void shouldBindPropertiesAndAssemblePublishingChainWhenEnabled() {
        this.contextRunner.withPropertyValues(
                        "gateweave.gateway-load-balancer.nginx.enabled=true",
                        "gateweave.gateway-load-balancer.nginx.gateway-group-id=blue",
                        "gateweave.gateway-load-balancer.nginx.configuration-path=target/nginx/blue.conf",
                        "gateweave.gateway-load-balancer.nginx.validation-command[0]=docker",
                        "gateweave.gateway-load-balancer.nginx.validation-command[1]=exec",
                        "gateweave.gateway-load-balancer.nginx.validation-command[2]=nginx",
                        "gateweave.gateway-load-balancer.nginx.validation-command[3]=nginx",
                        "gateweave.gateway-load-balancer.nginx.validation-command[4]=-t",
                        "gateweave.gateway-load-balancer.nginx.reload-command[0]=docker",
                        "gateweave.gateway-load-balancer.nginx.reload-command[1]=exec",
                        "gateweave.gateway-load-balancer.nginx.reload-command[2]=nginx",
                        "gateweave.gateway-load-balancer.nginx.reload-command[3]=nginx",
                        "gateweave.gateway-load-balancer.nginx.reload-command[4]=-s",
                        "gateweave.gateway-load-balancer.nginx.reload-command[5]=reload",
                        "gateweave.gateway-load-balancer.nginx.command-timeout=8s")
                .run(context -> {
                    assertThat(context).hasSingleBean(NginxLoadBalancerProperties.class);
                    assertThat(context).hasSingleBean(NginxCommandExecutor.class);
                    assertThat(context).hasSingleBean(NginxUpstreamConfigurationRenderer.class);
                    assertThat(context).hasSingleBean(GatewayLoadBalancerPublisher.class);
                    assertThat(context).hasSingleBean(RefreshGatewayLoadBalancerUseCase.class);
                    assertThat(context.getBean(RefreshGatewayLoadBalancerUseCase.class))
                            .isInstanceOf(DefaultGatewayLoadBalancerRefreshService.class);

                    NginxLoadBalancerProperties properties = context.getBean(NginxLoadBalancerProperties.class);
                    assertThat(properties.enabled()).isTrue();
                    assertThat(properties.gatewayGroupId()).isEqualTo("blue");
                    assertThat(properties.configurationPath()).isEqualTo(Path.of("target/nginx/blue.conf"));
                    assertThat(properties.validationCommand())
                            .containsExactly("docker", "exec", "nginx", "nginx", "-t");
                    assertThat(properties.reloadCommand())
                            .containsExactly("docker", "exec", "nginx", "nginx", "-s", "reload");
                    assertThat(properties.commandTimeout()).isEqualTo(Duration.ofSeconds(8));
                });
    }
}
