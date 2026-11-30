package com.lavyoung.gateweave.center.gateway.application;

import com.lavyoung.gateweave.center.shared.exception.BusinessException;

/**
 * 定义刷新网关负载均衡配置的应用用例。
 *
 * @author <a href="mailto:lavyoung1325@outlook.com">lavyoung</a>
 * @version 1.0.0
 * @date 2026/11/23
 */
public interface RefreshGatewayLoadBalancerUseCase {

    /**
     * 根据指定网关分组的当前在线节点刷新负载均衡配置。
     *
     * @param gatewayGroupId 网关分组标识
     * @return 本次配置刷新结果
     * @throws NullPointerException     gatewayGroupId 为 null 时抛出
     * @throws IllegalArgumentException gatewayGroupId 为空白时抛出
     * @throws BusinessException        当前分组没有在线节点时抛出
     */
    GatewayLoadBalancerRefreshResult refresh(String gatewayGroupId);
}
