package org.killze.acgbox.web.controller;

import org.killze.acgbox.dto.web.PublicCatalogPageDTO;
import org.killze.acgbox.exception.BusinessException;
import org.killze.acgbox.result.Result;
import org.killze.acgbox.result.ResultCode;
import org.killze.acgbox.vo.common.PageVO;
import org.killze.acgbox.vo.web.PublicCatalogVO;
import org.killze.acgbox.web.service.PublicCatalogService;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.WebDataBinder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.InitBinder;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.beans.PropertyEditorSupport;
import java.security.Principal;
import java.util.function.LongFunction;

/** 游客动画、书籍目录和详情的只读入口；登录后目录额外返回本人收藏状态。 */
@RestController
@RequestMapping("/web")
public class PublicCatalogController {
    private final PublicCatalogService catalogService;

    public PublicCatalogController(PublicCatalogService catalogService) {
        this.catalogService = catalogService;
    }

    /** 目录 URL 中的数值必须为十进制整数，不接受小数或十六进制形式。 */
    @InitBinder
    public void bindCatalogNumbers(WebDataBinder binder) {
        binder.registerCustomEditor(Long.class, new PropertyEditorSupport() {
            @Override
            public void setAsText(String text) {
                setValue(Long.valueOf(text));
            }
        });
    }

    /** 查询已公开的动画目录；个人收藏筛选必须携带公开站 JWT。 */
    @GetMapping("/anime/page")
    public ResponseEntity<Result<PageVO<PublicCatalogVO.Anime>>> pageAnime(
            Principal principal, PublicCatalogPageDTO pageDTO) {
        if (requiresLogin(pageDTO) && principal == null) {
            return ResponseEntity.status(401).build();
        }
        Long userId = optionalUserId(principal);
        return pageResponse(catalogService.pageAnime(pageDTO, userId), userId != null);
    }

    /** 查询已公开的书籍目录；个人收藏筛选必须携带公开站 JWT。 */
    @GetMapping("/book/page")
    public ResponseEntity<Result<PageVO<PublicCatalogVO.Book>>> pageBook(
            Principal principal, PublicCatalogPageDTO pageDTO) {
        if (requiresLogin(pageDTO) && principal == null) {
            return ResponseEntity.status(401).build();
        }
        Long userId = optionalUserId(principal);
        return pageResponse(catalogService.pageBook(pageDTO, userId), userId != null);
    }

    /** 获取动画目录可用的筛选选项。 */
    @GetMapping("/anime/filters")
    public Result<PublicCatalogVO.AnimeFilters> animeFilters() {
        return Result.success(catalogService.animeFilters());
    }

    /** 获取书籍目录可用的筛选选项。 */
    @GetMapping("/book/filters")
    public Result<PublicCatalogVO.BookFilters> bookFilters() {
        return Result.success(catalogService.bookFilters());
    }

    /** 查询单部公开动画详情。 */
    @GetMapping("/anime/detail/{id}")
    public ResponseEntity<Result<PublicCatalogVO.AnimeDetail>> detailAnime(@PathVariable String id) {
        return detail(id, catalogService::detailAnime);
    }

    /** 查询单部公开书籍详情。 */
    @GetMapping("/book/detail/{id}")
    public ResponseEntity<Result<PublicCatalogVO.BookDetail>> detailBook(@PathVariable String id) {
        return detail(id, catalogService::detailBook);
    }

    /** 非法 ID 返回 400；隐藏和不存在统一返回 404，不暴露作品状态。 */
    private <T> ResponseEntity<Result<T>> detail(String id, LongFunction<T> query) {
        long workId;
        try {
            workId = Long.parseLong(id);
        } catch (NumberFormatException e) {
            return ResponseEntity.badRequest().body(Result.error(ResultCode.BAD_REQUEST));
        }
        if (workId < 1 || workId > Integer.MAX_VALUE || !id.matches("[0-9]+")) {
            return ResponseEntity.badRequest().body(Result.error(ResultCode.BAD_REQUEST));
        }
        T data = query.apply(workId);
        return data == null ? ResponseEntity.status(404).body(Result.error(ResultCode.NOT_FOUND))
                : ResponseEntity.ok(Result.success(data));
    }

    /** 只有明确的个人收藏筛选才要求登录；省略或 ALL 对游客开放。 */
    private boolean requiresLogin(PublicCatalogPageDTO dto) {
        String filter = dto.getCollectionFilter();
        return "COLLECTED".equals(filter) || "UNCOLLECTED".equals(filter);
    }

    /** 公开站 JWT 的 subject 是账号 ID；游客没有 Principal。 */
    private Long optionalUserId(Principal principal) {
        if (principal == null) {
            return null;
        }
        try {
            return Long.parseLong(principal.getName());
        } catch (NumberFormatException exception) {
            throw new BusinessException("登录状态无效，请重新登录");
        }
    }

    /** 含个人收藏状态时禁止共享缓存，并始终声明响应随 Authorization 变化。 */
    private <T> ResponseEntity<Result<T>> pageResponse(T data, boolean authenticated) {
        var builder = ResponseEntity.ok().header(HttpHeaders.VARY, HttpHeaders.AUTHORIZATION);
        if (authenticated) {
            builder.cacheControl(CacheControl.noStore());
        }
        return builder.body(Result.success(data));
    }
}
