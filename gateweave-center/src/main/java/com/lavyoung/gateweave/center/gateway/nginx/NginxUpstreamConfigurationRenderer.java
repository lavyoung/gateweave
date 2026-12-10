package com.lavyoung.gateweave.center.gateway.nginx;

import com.lavyoung.gateweave.center.gateway.domain.GatewayNode;

import java.net.URI;
import java.util.List;
import java.util.Objects;

/**
 * 将在线网关节点快照渲染为 Nginx upstream 配置。
 *
 * <p>该类型只负责确定性文本生成，不访问文件系统、不执行 Nginx 命令，
 * 也不承担在线节点筛选职责。</p>
 *
 * @author <a href="mailto:lavyoung1325@outlook.com">lavyoung</a>
 * @version 1.0.0
 * @date 2026/12/10
 */
final class NginxUpstreamConfigurationRenderer {

    /**
     * 根据稳定有序的在线节点生成 Nginx upstream 配置。
     *
     * <p>当前 Nginx 主配置通过 HTTP 协议代理到 gateway_nodes，因此只接受没有业务路径的 HTTP 节点地址。
     * HTTPS、端口零和包含业务路径的地址必须在生成配置前失败，不能生成表面合法但无法工作的配置。</p>
     *
     * @param onlineNodes 稳定有序的在线节点快照
     * @return 使用 LF 换行的完整 upstream 配置
     * @throws NullPointerException     onlineNodes 或任一节点为 null 时抛出
     * @throws IllegalArgumentException 节点集合为空或节点地址不适用于当前 Nginx 配置时抛出
     */
    String render(List<GatewayNode> onlineNodes) {
        List<GatewayNode> checkedNodes =
                List.copyOf(Objects.requireNonNull(onlineNodes, "onlineNodes must not be null"));
        if (checkedNodes.isEmpty()) {
            throw new IllegalArgumentException("onlineNodes must not be empty");
        }

        StringBuilder configuration = new StringBuilder("""
                upstream gateway_nodes {
                    least_conn;

                """);
        for (GatewayNode node : checkedNodes) {
            configuration.append("    server ")
                    .append(upstreamAddress(node))
                    .append(" max_fails=2 fail_timeout=10s;\n");
        }
        configuration.append("""

                    keepalive 16;
                }
                """);
        return configuration.toString();
    }

    /**
     * 将节点公布地址转换为 Nginx upstream 使用的主机与端口。
     *
     * @param node 在线网关节点
     * @return 主机与端口，例如 127.0.0.1:8080 或 [2001:db8::1]:8080
     * @throws IllegalArgumentException 节点不是 HTTP 地址、包含业务路径或端口为零时抛出
     */
    private String upstreamAddress(GatewayNode node) {
        GatewayNode checkedNode = Objects.requireNonNull(node, "node must not be null");
        URI address = checkedNode.registration().advertisedAddress();
        String nodeId = checkedNode.registration().nodeId();

        if (!"http".equalsIgnoreCase(address.getScheme())) {
            throw new IllegalArgumentException("gateway node must advertise an HTTP endpoint: " + nodeId);
        }

        String path = address.getRawPath();
        if (path != null && !path.isEmpty() && !"/".equals(path)) {
            throw new IllegalArgumentException("gateway node endpoint must not contain a path: " + nodeId);
        }

        int configuredPort = address.getPort();
        if (configuredPort == 0) {
            throw new IllegalArgumentException("gateway node endpoint port must be greater than zero: " + nodeId);
        }

        int upstreamPort = configuredPort < 0 ? 80 : configuredPort;
        return address.getHost() + ":" + upstreamPort;
    }
}
