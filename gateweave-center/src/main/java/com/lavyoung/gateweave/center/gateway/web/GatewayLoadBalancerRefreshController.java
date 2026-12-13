package com.lavyoung.gateweave.center.gateway.web;

import com.lavyoung.gateweave.center.gateway.application.GatewayLoadBalancerRefreshResult;
import com.lavyoung.gateweave.center.gateway.application.RefreshGatewayLoadBalancerUseCase;
import com.lavyoung.gateweave.center.gateway.web.response.GatewayLoadBalancerRefreshResponse;
import com.lavyoung.gateweave.center.web.LocalizedResultFactory;
import com.lavyoung.gateweave.contract.web.Result;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Objects;

/**
 * 提供网关负载配置刷新管理接口。
 *
 * @author <a href="mailto:lavyoung1325@outlook.com">lavyoung</a>
 * @version 1.0.0
 * @date 2026/12/14
 */
@RestController
@RequestMapping("/gateway-groups/{gatewayGroupId}/load-balancer")
@ConditionalOnProperty(prefix = "gateweave.gateway-load-balancer.nginx", name = "enabled",
        havingValue = "true")
public class GatewayLoadBalancerRefreshController {

    private final RefreshGatewayLoadBalancerUseCase refreshGatewayLoadBalancerUseCase;
    private final LocalizedResultFactory resultFactory;

    /**
     * 创建网关负载配置刷新 Controller。
     *
     * @param refreshGatewayLoadBalancerUseCase 网关负载配置刷新用例
     * @param resultFactory                     本地化统一响应工厂
     * @throws NullPointerException 任一依赖为 null 时抛出
     */
    public GatewayLoadBalancerRefreshController(
            RefreshGatewayLoadBalancerUseCase refreshGatewayLoadBalancerUseCase,
            LocalizedResultFactory resultFactory) {
        this.refreshGatewayLoadBalancerUseCase = Objects.requireNonNull(refreshGatewayLoadBalancerUseCase,
                "refreshGatewayLoadBalancerUseCase must not be null");
        this.resultFactory = Objects.requireNonNull(resultFactory, "resultFactory must not be null");
    }

    /**
     * 根据指定网关分组的在线节点刷新负载配置。
     *
     * @param gatewayGroupId 网关分组标识
     * @return 统一包装的负载配置刷新结果
     */
    @PostMapping("/refresh")
    public Result<GatewayLoadBalancerRefreshResponse> refresh(@PathVariable String gatewayGroupId) {
        GatewayLoadBalancerRefreshResult result = this.refreshGatewayLoadBalancerUseCase.refresh(gatewayGroupId);
        return this.resultFactory.success(GatewayLoadBalancerRefreshResponse.from(result));
    }
}
