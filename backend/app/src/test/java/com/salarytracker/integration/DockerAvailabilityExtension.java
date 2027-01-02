package com.salarytracker.integration;

import org.junit.jupiter.api.extension.ConditionEvaluationResult;
import org.junit.jupiter.api.extension.ExecutionCondition;
import org.junit.jupiter.api.extension.ExtensionContext;
import org.testcontainers.DockerClientFactory;

/**
 * 防止 CI 或显式要求 Docker 的验证环境静默跳过 Testcontainers 集成测试。
 * 本地无 Docker 时保持跳过；当 {@code -Drequire.docker=true} 或环境变量 {@code CI=true} 时直接失败。
 */
public class DockerAvailabilityExtension implements ExecutionCondition {
    @Override
    public ConditionEvaluationResult evaluateExecutionCondition(ExtensionContext context) {
        boolean dockerAvailable = false;
        try {
            dockerAvailable = DockerClientFactory.instance().isDockerAvailable();
        } catch (Throwable ignored) {
            dockerAvailable = false;
        }
        if (dockerAvailable) {
            return ConditionEvaluationResult.enabled("Docker 可用");
        }
        boolean requireDocker = Boolean.getBoolean("require.docker")
                || "true".equalsIgnoreCase(System.getenv("CI"));
        if (requireDocker) {
            throw new IllegalStateException(
                    "检测到 require.docker=true 或 CI=true，但 Docker 不可用；拒绝静默跳过 Testcontainers 集成测试");
        }
        return ConditionEvaluationResult.disabled("本地 Docker 不可用，跳过 Testcontainers 集成测试");
    }
}
