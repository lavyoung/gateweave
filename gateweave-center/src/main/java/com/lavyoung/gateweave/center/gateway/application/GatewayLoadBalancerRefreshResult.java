package com.lavyoung.gateweave.center.gateway.application;

import java.util.Objects;

/**
 * 表示一次网关负载均衡配置刷新结果。
 *
 * @param gatewayGroupId  网关分组标识
 * @param onlineNodeCount 本次参与配置发布的在线节点数量
 * @param changed         是否实际应用了新配置
 * @author <a href="mailto:lavyoung1325@outlook.com">lavyoung</a>
 * @version 1.0.0
 * @date 2026/11/23
 */
public record GatewayLoadBalancerRefreshResult(String gatewayGroupId, int onlineNodeCount, boolean changed) {

    /**
     * 创建负载均衡配置刷新结果。
     *
     * @throws NullPointerException     gatewayGroupId 为 null 时抛出
     * @throws IllegalArgumentException gatewayGroupId 为空白或在线节点数量小于 1 时抛出
     */
    public GatewayLoadBalancerRefreshResult {
        gatewayGroupId = Objects.requireNonNull(gatewayGroupId, "gatewayGroupId must not be null").strip();
        if (gatewayGroupId.isEmpty()) {
            throw new IllegalArgumentException("gatewayGroupId must not be blank");
        }
        if (onlineNodeCount < 1) {
            throw new IllegalArgumentException("onlineNodeCount must be greater than zero");
        }
    }
}
