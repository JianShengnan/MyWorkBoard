package com.salarytracker.ai.approval;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.salarytracker.ai.action.PendingAction;
import com.salarytracker.ai.action.PendingActionService;
import com.salarytracker.ai.tool.ToolResult;
import com.salarytracker.identity.CurrentUserResolver;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Service
public class AgentApprovalService {
    private final AgentApprovalRepository repository;
    private final PendingActionService actions;
    private final List<AgentApprovalExecutor> executors;
    private final CurrentUserResolver currentUser;
    private final ObjectMapper mapper;
    private final TransactionTemplate txTemplate;

    public AgentApprovalService(AgentApprovalRepository repository, PendingActionService actions,
                                List<AgentApprovalExecutor> executors, CurrentUserResolver currentUser,
                                ObjectMapper mapper) {
        this(repository, actions, executors, currentUser, mapper, null);
    }

    @Autowired
    public AgentApprovalService(AgentApprovalRepository repository, PendingActionService actions,
                                List<AgentApprovalExecutor> executors, CurrentUserResolver currentUser,
                                ObjectMapper mapper, PlatformTransactionManager transactionManager) {
        this.repository = repository;
        this.actions = actions;
        this.executors = List.copyOf(executors);
        this.currentUser = currentUser;
        this.mapper = mapper;
        this.txTemplate = transactionManager == null ? null : new TransactionTemplate(transactionManager);
    }

    @Transactional
    public AgentApproval create(PendingAction action, String bookId, String summary, JsonNode payload) {
        Instant now = Instant.now();
        AgentApproval approval = new AgentApproval(UUID.randomUUID().toString(), action.userId(), action.id(),
                action.toolName(), action.toolVersion(), bookId, ApprovalStatus.PENDING, summary, json(payload), null,
                action.expiresAt(), null, null, null, now, now);
        repository.insert(approval);
        return approval;
    }

    public List<AgentApproval> list(String status) {
        ApprovalStatus filter = status == null || status.isBlank() ? null : ApprovalStatus.valueOf(status.toUpperCase());
        return repository.list(currentUser.id(), filter).stream().map(this::expireIfNeeded).toList();
    }

    public AgentApproval get(String id) {
        return expireIfNeeded(required(id));
    }

    @Transactional
    public AgentApproval reject(String id) {
        long userId = currentUser.id();
        AgentApproval approval = expireIfNeeded(required(id));
        if (approval.status() == ApprovalStatus.REJECTED) return approval;
        if (approval.status() != ApprovalStatus.PENDING) throw new IllegalStateException("审批当前不可拒绝");
        Instant now = Instant.now();
        if (!repository.transition(id, userId, ApprovalStatus.PENDING, ApprovalStatus.REJECTED, null, now)) {
            throw new IllegalStateException("审批状态已变化，请刷新后重试");
        }
        actions.reject(approval.actionId(), userId);
        return required(id);
    }

    public AgentApproval approveAndExecute(String id) {
        long userId = currentUser.id();
        AgentApproval approval = txTemplate != null
                ? txTemplate.execute(status -> claimForExecution(id, userId))
                : claimForExecution(id, userId);
        if (approval == null) return required(id);
        if (approval.status() == ApprovalStatus.COMPLETED || approval.status() == ApprovalStatus.FAILED) {
            return approval;
        }
        AgentApprovalExecutor executor = executors.stream()
                .filter(candidate -> candidate.supports(approval.toolName()))
                .findFirst().orElse(null);
        ToolResult result;
        if (executor == null) {
            result = ToolResult.failed("审批操作暂不支持执行", mapper.createObjectNode(), approval.actionId());
        } else {
            try {
                result = executor.commit(approval.actionId());
            } catch (RuntimeException exception) {
                result = ToolResult.failed(
                        exception.getMessage() == null || exception.getMessage().isBlank()
                                ? "审批执行失败" : exception.getMessage(),
                        mapper.createObjectNode().put("actionId", approval.actionId()),
                        approval.actionId());
            }
        }
        ToolResult finalResult = result;
        ApprovalStatus finalStatus = finalResult.status().name().equals("COMPLETED")
                ? ApprovalStatus.COMPLETED : ApprovalStatus.FAILED;
        if (txTemplate != null) {
            txTemplate.executeWithoutResult(status -> repository.transition(
                    id, userId, ApprovalStatus.EXECUTING, finalStatus, json(mapper.valueToTree(finalResult)), Instant.now()));
        } else {
            repository.transition(
                    id, userId, ApprovalStatus.EXECUTING, finalStatus, json(mapper.valueToTree(finalResult)), Instant.now());
        }
        return required(id);
    }

    private AgentApproval claimForExecution(String id, long userId) {
        AgentApproval approval = expireIfNeeded(required(id));
        if (approval.status() == ApprovalStatus.COMPLETED || approval.status() == ApprovalStatus.FAILED) return approval;
        if (approval.status() != ApprovalStatus.PENDING) throw new IllegalStateException("审批当前不可批准");
        Instant now = Instant.now();
        if (!repository.transition(id, userId, ApprovalStatus.PENDING, ApprovalStatus.APPROVED, null, now)) {
            throw new IllegalStateException("审批状态已变化，请刷新后重试");
        }
        actions.approve(approval.actionId(), userId);
        if (!repository.transition(id, userId, ApprovalStatus.APPROVED, ApprovalStatus.EXECUTING, null, Instant.now())) {
            throw new IllegalStateException("审批执行状态已变化");
        }
        return required(id);
    }

    private AgentApproval expireIfNeeded(AgentApproval approval) {
        if (approval.status() == ApprovalStatus.PENDING && approval.expiresAt().isBefore(Instant.now())) {
            repository.transition(approval.id(), approval.userId(), ApprovalStatus.PENDING,
                    ApprovalStatus.EXPIRED, null, Instant.now());
            try {
                actions.transition(approval.actionId(), approval.userId(), com.salarytracker.ai.action.ActionStatus.EXPIRED);
            } catch (RuntimeException ignored) {
                // action may already be terminal; approval expiry remains authoritative for this request.
            }
            return required(approval.id());
        }
        return approval;
    }

    private AgentApproval required(String id) {
        return repository.find(id, currentUser.id()).orElseThrow(() -> new IllegalArgumentException("审批不存在"));
    }

    private String json(JsonNode value) {
        try {
            return mapper.writeValueAsString(value);
        } catch (JsonProcessingException exception) {
            throw new IllegalArgumentException("无法保存审批摘要", exception);
        }
    }
}
