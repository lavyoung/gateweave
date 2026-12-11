package com.lavyoung.gateweave.center.gateway.nginx;

/**
 * 定义 Nginx 配置校验和重载命令的执行边界。
 *
 * <p>文件发布适配器不感知 Nginx 运行在宿主机、容器还是远程部署代理中，
 * 具体命令和超时策略由基础设施实现负责。</p>
 *
 * @author <a href="mailto:lavyoung1325@outlook.com">lavyoung</a>
 * @version 1.0.0
 * @date 2026/12/10
 */
interface NginxCommandExecutor {

    /**
     * 校验当前磁盘上的正式 Nginx 配置。
     *
     * @throws RuntimeException 配置无效、命令超时或命令执行失败时抛出
     */
    void validateConfiguration();

    /**
     * 重新加载当前磁盘上的正式 Nginx 配置。
     *
     * @throws RuntimeException 命令超时或命令执行失败时抛出
     */
    void reload();
}
