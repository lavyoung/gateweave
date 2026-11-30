package com.lavyoung.gateweave.center.gateway.application;

import com.lavyoung.gateweave.center.gateway.domain.GatewayNode;

import java.util.List;

/**
 * 定义网关负载均衡配置的发布边界。
 *
 * <p>应用层只提供网关分组及在线节点快照，不感知 Nginx 配置格式、
 * 文件系统、容器名称或配置重载命令。</p>
 *
 * @author <a href="mailto:lavyoung1325@outlook.com">lavyoung</a>
 * @version 1.0.0
 * @date 2026/11/23
 */
public interface GatewayLoadBalancerPublisher {

    /**
     * 发布指定网关分组的负载均衡配置。
     *
     * <p>实现必须保证配置校验、替换和重载的原子性。节点集合与当前配置一致时，
     * 应跳过重复重载并返回 false。</p>
     *
     * @param gatewayGroupId 网关分组标识
     * @param onlineNodes    稳定有序且不可变的在线节点快照
     * @return 应用了新配置时返回 true，配置未变化时返回 false
     * @throws NullPointerException     任一参数或节点元素为 null 时抛出
     * @throws IllegalArgumentException 节点集合为空时抛出
     * @throws RuntimeException         配置生成、校验、替换或重载失败时抛出
     */
    boolean publish(String gatewayGroupId, List<GatewayNode> onlineNodes);
}
