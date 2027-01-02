package com.salarytracker.platform;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.resource.NoResourceFoundException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@RestControllerAdvice
public class ApiExceptionHandler {
    private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);
    @ExceptionHandler(ConflictException.class)
    public ResponseEntity<ApiProblem> conflict(ConflictException exception, HttpServletRequest request) {
        return problem(HttpStatus.CONFLICT, "REVISION_CONFLICT", exception.getMessage(), request,
                exception.getServerRevision());
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ApiProblem> badRequest(IllegalArgumentException exception, HttpServletRequest request) {
        return problem(HttpStatus.BAD_REQUEST, "INVALID_REQUEST", exception.getMessage(), request, null);
    }

    @ExceptionHandler(UnauthorizedException.class)
    public ResponseEntity<ApiProblem> unauthorized(UnauthorizedException exception, HttpServletRequest request) {
        return problem(HttpStatus.UNAUTHORIZED, "UNAUTHORIZED", exception.getMessage(), request, null);
    }

    @ExceptionHandler(ForbiddenException.class)
    public ResponseEntity<ApiProblem> forbidden(ForbiddenException exception, HttpServletRequest request) {
        return problem(HttpStatus.FORBIDDEN, "LEDGER_FORBIDDEN", exception.getMessage(), request, null);
    }

    @ExceptionHandler(SyncResetRequiredException.class)
    public ResponseEntity<ApiProblem> syncReset(SyncResetRequiredException exception, HttpServletRequest request) {
        return problem(HttpStatus.GONE, "SYNC_RESET_REQUIRED", exception.getMessage(), request, null);
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentNotValidException.class,
            MissingRequestHeaderException.class})
    public ResponseEntity<ApiProblem> invalidRequest(Exception exception, HttpServletRequest request) {
        return problem(HttpStatus.BAD_REQUEST, "INVALID_REQUEST", "请求内容或参数无效", request, null);
    }

    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<ApiProblem> notFound(NoResourceFoundException exception, HttpServletRequest request) {
        return problem(HttpStatus.NOT_FOUND, "NOT_FOUND", "请求的资源不存在", request, null);
    }

    @ExceptionHandler(NotFoundException.class)
    public ResponseEntity<ApiProblem> notFound(NotFoundException exception, HttpServletRequest request) {
        return problem(HttpStatus.NOT_FOUND, "NOT_FOUND", exception.getMessage(), request, null);
    }

    @ExceptionHandler(UpstreamException.class)
    public ResponseEntity<ApiProblem> upstream(UpstreamException exception, HttpServletRequest request) {
        return problem(HttpStatus.BAD_GATEWAY, "UPSTREAM_UNAVAILABLE", exception.getMessage(), request, null);
    }

    @ExceptionHandler(TooManyRequestsException.class)
    public ResponseEntity<ApiProblem> rateLimited(TooManyRequestsException exception, HttpServletRequest request) {
        return problem(HttpStatus.TOO_MANY_REQUESTS, "RATE_LIMITED", exception.getMessage(), request, null);
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ApiProblem> accessDenied(AccessDeniedException exception, HttpServletRequest request) {
        return problem(HttpStatus.FORBIDDEN, "FORBIDDEN", "没有执行此操作的权限", request, null);
    }

    @ExceptionHandler(AuthenticationException.class)
    public ResponseEntity<ApiProblem> authenticationFailed(AuthenticationException exception, HttpServletRequest request) {
        return problem(HttpStatus.UNAUTHORIZED, "UNAUTHORIZED", "请先登录", request, null);
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<ApiProblem> payloadTooLarge(MaxUploadSizeExceededException exception,
                                                      HttpServletRequest request) {
        return problem(HttpStatus.PAYLOAD_TOO_LARGE, "PAYLOAD_TOO_LARGE", "上传文件超过大小限制", request, null);
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<ApiProblem> responseStatus(ResponseStatusException exception, HttpServletRequest request) {
        HttpStatus status = HttpStatus.resolve(exception.getStatusCode().value());
        if (status == null) status = HttpStatus.INTERNAL_SERVER_ERROR;
        String detail = exception.getReason() != null && !exception.getReason().isBlank()
                ? exception.getReason()
                : (status == HttpStatus.NOT_FOUND ? "请求的资源不存在" : status.getReasonPhrase());
        return problem(status, status.name(), detail, request, null);
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<ApiProblem> methodNotAllowed(HttpRequestMethodNotSupportedException exception,
                                                       HttpServletRequest request) {
        return problem(HttpStatus.METHOD_NOT_ALLOWED, "METHOD_NOT_ALLOWED", "请求方法不受支持", request, null);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiProblem> internal(Exception exception, HttpServletRequest request) {
        log.error("Unhandled API exception trace_id={} method={} uri={}",
                TraceIds.current(), request.getMethod(), request.getRequestURI(), exception);
        return problem(HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_ERROR", "服务暂时不可用", request, null);
    }

    private ResponseEntity<ApiProblem> problem(HttpStatus status, String code, String detail,
                                               HttpServletRequest request, Long serverRevision) {
        ApiProblem result = ApiProblem.of(status, code, detail, request, serverRevision);
        return ResponseEntity.status(status)
                .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .body(result);
    }
}
