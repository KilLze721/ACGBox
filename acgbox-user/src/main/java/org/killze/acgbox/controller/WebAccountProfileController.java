package org.killze.acgbox.controller;

import org.killze.acgbox.dto.web.WebAccountProfileDTO;
import org.killze.acgbox.exception.BusinessException;
import org.killze.acgbox.result.Result;
import org.killze.acgbox.result.ResultCode;
import org.killze.acgbox.service.impl.WebAccountProfileService;
import org.killze.acgbox.vo.web.WebAccountProfileVO;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartHttpServletRequest;

import java.util.List;

/** 公开站本人资料，只使用已经通过签名、受众和账号校验的 JWT。 */
@RestController
@RequestMapping("/web/account/profile")
public class WebAccountProfileController {
    private final WebAccountProfileService service;

    public WebAccountProfileController(WebAccountProfileService service) {
        this.service = service;
    }

    @GetMapping
    public Result<WebAccountProfileVO> get(@AuthenticationPrincipal Jwt jwt) {
        return Result.success(service.get(Long.valueOf(jwt.getSubject()), version(jwt)));
    }

    /** 每次接收完整文本字段；文件只能用 avatar 字段上传。 */
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public Result<WebAccountProfileVO> save(@AuthenticationPrincipal Jwt jwt, MultipartHttpServletRequest request) {
        var dto = new WebAccountProfileDTO(field(request, "nickname"), field(request, "bio"), field(request, "avatarAction"));
        var files = request.getFiles("avatar");
        int total = request.getMultiFileMap().values().stream().mapToInt(List::size).sum();
        if (total > 1 || total != files.size()) throw new BusinessException("只允许通过 avatar 字段上传一个头像");
        return Result.success(service.save(Long.valueOf(jwt.getSubject()), version(jwt), dto,
                files.isEmpty() ? null : files.getFirst()));
    }

    /** 覆盖鉴权完成后、并发注销或禁用导致的失效。 */
    @ExceptionHandler(InvalidBearerTokenException.class)
    public ResponseEntity<Result<Void>> invalidSession() {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Result.error(ResultCode.UNAUTHORIZED));
    }

    private String field(MultipartHttpServletRequest request, String name) {
        String[] values = request.getParameterValues(name);
        if (values == null || values.length != 1) throw new BusinessException("表单必须包含唯一的 " + name + " 字段");
        return values[0];
    }

    private long version(Jwt jwt) {
        return ((Number) jwt.getClaim("token_version")).longValue();
    }
}
