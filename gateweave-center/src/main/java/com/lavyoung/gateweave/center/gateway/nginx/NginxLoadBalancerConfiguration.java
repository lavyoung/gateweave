package com.lavyoung.gateweave.center.gateway.nginx;

import com.lavyoung.gateweave.center.gateway.application.GatewayLoadBalancerPublisher;
import com.lavyoung.gateweave.center.gateway.application.GatewayNodeQueryRepository;
import com.lavyoung.gateweave.center.gateway.application.RefreshGatewayLoadBalancerUseCase;
import com.lavyoung.gateweave.center.gateway.application.service.DefaultGatewayLoadBalancerRefreshService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 装配基于 Nginx 的网关负载配置发布链路。
 *
 * @author <a href="mailto:lavyoung1325@outlook.com">lavyoung</a>
 * @version 1.0.0
 * @date 2026/12/14
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(NginxLoadBalancerProperties.class)
@ConditionalOnProperty(prefix = "gateweave.gateway-load-balancer.nginx", name = "enabled",
        havingValue = "true")
public class NginxLoadBalancerConfiguration {

    /**
     * 创建 Nginx 命令执行适配器。
     *
     * @param properties Nginx 负载配置发布参数
     * @return Nginx 命令执行适配器
     */
    @Bean
    NginxCommandExecutor nginxCommandExecutor(NginxLoadBalancerProperties properties) {
        return new CommonsExecNginxCommandExecutor(properties.validationCommand(), properties.reloadCommand(),
                properties.commandTimeout());
    }

    /**
     * 创建 Nginx upstream 配置渲染器。
     *
     * @return Nginx upstream 配置渲染器
     */
    @Bean
    NginxUpstreamConfigurationRenderer nginxUpstreamConfigurationRenderer() {
        return new NginxUpstreamConfigurationRenderer();
    }

    /**
     * 创建 Nginx 负载配置发布适配器。
     *
     * @param properties      Nginx 负载配置发布参数
     * @param renderer        Nginx upstream 配置渲染器
     * @param commandExecutor Nginx 命令执行适配器
     * @return 网关负载配置发布端口
     */
    @Bean
    GatewayLoadBalancerPublisher gatewayLoadBalancerPublisher(NginxLoadBalancerProperties properties,
            NginxUpstreamConfigurationRenderer renderer, NginxCommandExecutor commandExecutor) {
        return new NginxGatewayLoadBalancerPublisher(properties.gatewayGroupId(), properties.configurationPath(),
                renderer, commandExecutor);
    }

    /**
     * 创建网关负载配置刷新用例。
     *
     * @param gatewayNodeQueryRepository 网关节点查询端口
     * @param gatewayLoadBalancerPublisher 网关负载配置发布端口
     * @return 网关负载配置刷新用例
     */
    @Bean
    RefreshGatewayLoadBalancerUseCase refreshGatewayLoadBalancerUseCase(
            GatewayNodeQueryRepository gatewayNodeQueryRepository,
            GatewayLoadBalancerPublisher gatewayLoadBalancerPublisher) {
        return new DefaultGatewayLoadBalancerRefreshService(gatewayNodeQueryRepository,
                gatewayLoadBalancerPublisher);
    }
}
