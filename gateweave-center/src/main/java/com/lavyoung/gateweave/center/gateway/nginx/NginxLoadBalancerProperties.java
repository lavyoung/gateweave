package com.lavyoung.gateweave.center.gateway.nginx;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.nio.file.Path;
import java.time.Duration;
import java.util.List;

/**
 * 定义 Nginx 负载配置发布参数。
 *
 * @param enabled           是否启用 Nginx 发布
 * @param gatewayGroupId    当前 Nginx 负责的网关分组
 * @param configurationPath upstream 配置文件路径
 * @param validationCommand Nginx 配置校验命令
 * @param reloadCommand     Nginx 重载命令
 * @param commandTimeout    命令执行超时时间
 * @author <a href="mailto:lavyoung1325@outlook.com">lavyoung</a>
 * @version 1.0.0
 * @date 2026/12/14
 */
@ConfigurationProperties("gateweave.gateway-load-balancer.nginx")
public record NginxLoadBalancerProperties(
        @DefaultValue("false") boolean enabled,
        @DefaultValue("default") String gatewayGroupId,
        @DefaultValue("/etc/nginx/conf.d/gateweave-upstream.conf") Path configurationPath,
        @DefaultValue({"nginx", "-t"}) List<String> validationCommand,
        @DefaultValue({"nginx", "-s", "reload"}) List<String> reloadCommand,
        @DefaultValue("5s") Duration commandTimeout) {
}
