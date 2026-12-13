package com.lavyoung.gateweave.center.gateway.web.response;

import com.lavyoung.gateweave.center.gateway.application.GatewayLoadBalancerRefreshResult;

import java.util.Objects;

/**
 * 表示一次网关负载配置刷新结果。
 *
 * @param gatewayGroupId  网关分组标识
 * @param onlineNodeCount 参与发布的在线节点数量
 * @param changed         是否实际修改了配置
 * @author <a href="mailto:lavyoung1325@outlook.com">lavyoung</a>
 * @version 1.0.0
 * @date 2026/12/14
 */
public record GatewayLoadBalancerRefreshResponse(String gatewayGroupId, int onlineNodeCount, boolean changed) {

    /**
     * 将应用层刷新结果转换为 HTTP 响应。
     *
     * @param result 应用层刷新结果
     * @return HTTP 刷新响应
     * @throws NullPointerException result 为 null 时抛出
     */
    public static GatewayLoadBalancerRefreshResponse from(GatewayLoadBalancerRefreshResult result) {
        Objects.requireNonNull(result, "result must not be null");
        return new GatewayLoadBalancerRefreshResponse(result.gatewayGroupId(), result.onlineNodeCount(),
                result.changed());
    }
}
