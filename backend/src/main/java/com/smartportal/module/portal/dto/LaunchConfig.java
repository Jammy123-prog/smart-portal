package com.smartportal.module.portal.dto;

import java.util.List;
import java.util.Map;

/**
 * 应用的启动方案：按顺序启动若干本机服务。
 * 仅管理员可保存；任何登录用户都可以按已保存的方案启动。
 */
public record LaunchConfig(List<LaunchService> services) {

    public boolean hasNoServices() {
        return services == null || services.isEmpty();
    }

    public static LaunchConfig empty() {
        return new LaunchConfig(List.of());
    }

    /**
     * @param name        服务名称
     * @param dir         工作目录（本机绝对路径）
     * @param command     启动命令
     * @param env         附加环境变量
     * @param healthUrl   就绪探测地址（任选其一，可空）
     * @param port        就绪探测端口（任选其一，可空）
     * @param waitSeconds 最长等待秒数
     * @param required    是否必须成功
     */
    public record LaunchService(String name, String dir, String command, Map<String, String> env,
                                String healthUrl, Integer port, Integer waitSeconds, Boolean required) {
        public boolean isRequired() {
            return required == null || required;
        }

        public int waitSec() {
            return waitSeconds == null ? 40 : waitSeconds;
        }
    }

    /** 目录分析结果：给出的项目可以怎样启动、依赖哪些地址 */
    public record ProjectDraft(String dir, String name, String kind, String packageManager, String command,
                               boolean installNeeded, Integer listenPort, List<Dep> dependsOn, List<String> notes) {
        public record Dep(String url, Integer port, boolean local, boolean listening) {
        }
    }
}
