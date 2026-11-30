package com.lavyoung.gateweave.center.gateway.application.service;

import com.lavyoung.gateweave.center.gateway.application.GatewayLoadBalancerPublisher;
import com.lavyoung.gateweave.center.gateway.application.GatewayLoadBalancerRefreshResult;
import com.lavyoung.gateweave.center.gateway.application.GatewayNodeQueryRepository;
import com.lavyoung.gateweave.center.gateway.application.RefreshGatewayLoadBalancerUseCase;
import com.lavyoung.gateweave.center.gateway.domain.GatewayNode;
import com.lavyoung.gateweave.center.shared.exception.BusinessException;
import com.lavyoung.gateweave.contract.error.GatewayResponseCode;

import java.util.List;
import java.util.Objects;

/**
 * 编排网关负载均衡配置刷新流程。
 *
 * <p>应用服务读取指定网关分组的在线节点快照，拒绝发布空节点配置，
 * 再将不可变节点列表交给技术无关的发布端口。</p>
 *
 * @author <a href="mailto:lavyoung1325@outlook.com">lavyoung</a>
 * @version 1.0.0
 * @date 2026/11/23
 */
public class DefaultGatewayLoadBalancerRefreshService implements RefreshGatewayLoadBalancerUseCase {

    private final GatewayNodeQueryRepository gatewayNodeQueryRepository;
    private final GatewayLoadBalancerPublisher loadBalancerPublisher;

    /**
     * 创建网关负载均衡配置刷新服务。
     *
     * @param gatewayNodeQueryRepository 网关节点查询端口
     * @param loadBalancerPublisher      负载均衡配置发布端口
     * @throws NullPointerException 任一依赖为 null 时抛出
     */
    public DefaultGatewayLoadBalancerRefreshService(GatewayNodeQueryRepository gatewayNodeQueryRepository,
            GatewayLoadBalancerPublisher loadBalancerPublisher) {
        this.gatewayNodeQueryRepository =
                Objects.requireNonNull(gatewayNodeQueryRepository, "gatewayNodeQueryRepository must not be null");
        this.loadBalancerPublisher =
                Objects.requireNonNull(loadBalancerPublisher, "loadBalancerPublisher must not be null");
    }

    @Override
    public GatewayLoadBalancerRefreshResult refresh(String gatewayGroupId) {
        gatewayGroupId = Objects.requireNonNull(gatewayGroupId, "gatewayGroupId must not be null").strip();
        if (gatewayGroupId.isEmpty()) {
            throw new IllegalArgumentException("gatewayGroupId must not be blank");
        }
        List<GatewayNode> onlineNodes = this.gatewayNodeQueryRepository.findOnlineByGatewayGroupId(gatewayGroupId);
        if (onlineNodes.isEmpty()) {
            throw new BusinessException(GatewayResponseCode.GATEWAY_GROUP_HAS_NO_ONLINE_NODE, gatewayGroupId);
        }
        List<GatewayNode> nodeSnapshot = List.copyOf(onlineNodes);
        boolean changed = this.loadBalancerPublisher.publish(gatewayGroupId, nodeSnapshot);
        return new GatewayLoadBalancerRefreshResult(gatewayGroupId, nodeSnapshot.size(), changed);
    }
}
