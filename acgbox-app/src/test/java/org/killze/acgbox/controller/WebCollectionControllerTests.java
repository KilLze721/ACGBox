package org.killze.acgbox.controller;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.killze.acgbox.config.JwtConfig;
import org.killze.acgbox.config.SecurityConfig;
import org.killze.acgbox.entity.user.UserAccount;
import org.killze.acgbox.exception.BusinessException;
import org.killze.acgbox.exception.GlobalExceptionHandler;
import org.killze.acgbox.mapper.UserAccountMapper;
import org.killze.acgbox.vo.web.WebCollectionVO;
import org.killze.acgbox.vo.web.WebRatingSummaryVO;
import org.killze.acgbox.web.controller.AccountCollectionController;
import org.killze.acgbox.web.controller.CatalogRatingController;
import org.killze.acgbox.web.service.CatalogTarget;
import org.killze.acgbox.web.service.CollectionService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.junit.jupiter.web.SpringJUnitWebConfig;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 收藏、评分与社区评分接口的认证、请求校验和响应形状测试。
 *
 * 使用真实 Spring Security 过滤链，收藏服务使用模拟对象，不连接数据库。
 */
@SpringJUnitWebConfig(WebCollectionControllerTests.TestConfig.class)
@TestPropertySource(properties = {
        "jwt.secret=MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=",
        "jwt.issuer=acgbox-admin",
        "jwt.audience=acgbox-admin",
        "jwt.web-audience=acgbox-web",
        "jwt.expiration=7200"
})
class WebCollectionControllerTests {

    private static final String COLLECTION = "/web/account/collection";
    private static final String STATUS_PATH = COLLECTION + "/status";
    private static final String RATING_PATH = COLLECTION + "/rating";
    private static final String SAVE_PATH = COLLECTION + "/save";
    private static final String SUMMARY = "/web/catalog/rating-summary";
    private static final CatalogTarget ANIME_7 = CatalogTarget.of("ANIME", 7);

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private JwtEncoder jwtEncoder;

    @MockitoBean
    private CollectionService collectionService;

    @MockitoBean
    private UserAccountMapper userAccountMapper;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), ""), UserAccount.class);
        UserAccount account = UserAccount.builder()
                .id(1L).username("box_0001").role("USER").enabled(true).tokenVersion(0L).build();
        when(userAccountMapper.selectOne(any())).thenReturn(account);
        mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    }

    @Test
    void shouldRequirePublicAudienceForOwnCollection() throws Exception {
        mockMvc.perform(get(COLLECTION).param("targetType", "ANIME").param("targetId", "7"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post(STATUS_PATH).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"targetType\":\"ANIME\",\"targetId\":7,\"status\":\"WANT\"}"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post(RATING_PATH).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"targetType\":\"ANIME\",\"targetId\":7,\"rating\":8}"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post(SAVE_PATH).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"targetType\":\"ANIME\",\"targetId\":7,\"status\":\"WANT\",\"rating\":null}"))
                .andExpect(status().isUnauthorized());

        String management = createToken("ADMIN", "1", 0L, "acgbox-admin");
        mockMvc.perform(get(COLLECTION).param("targetType", "ANIME").param("targetId", "7")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + management))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(collectionService);
    }

    @Test
    void shouldReadOwnCollection() throws Exception {
        when(collectionService.get(1L, ANIME_7)).thenReturn(new WebCollectionVO("DOING", 8));

        mockMvc.perform(get(COLLECTION).param("targetType", "ANIME").param("targetId", "7")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + webToken()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.status").value("DOING"))
                .andExpect(jsonPath("$.data.rating").value(8));

        verify(collectionService).get(1L, ANIME_7);
    }

    @Test
    void shouldReadEmptyCollectionWithNulls() throws Exception {
        when(collectionService.get(1L, ANIME_7)).thenReturn(new WebCollectionVO(null, null));

        mockMvc.perform(get(COLLECTION).param("targetType", "ANIME").param("targetId", "7")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + webToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value(nullValue()))
                .andExpect(jsonPath("$.data.rating").value(nullValue()));
    }

    @Test
    void shouldSaveStatusAndCancelWithExplicitNull() throws Exception {
        when(collectionService.saveStatus(eq(1L), eq(ANIME_7), eq("DOING")))
                .thenReturn(new WebCollectionVO("DOING", 8));
        when(collectionService.saveStatus(eq(1L), eq(ANIME_7), isNull()))
                .thenReturn(new WebCollectionVO(null, null));

        mockMvc.perform(post(STATUS_PATH).contentType(MediaType.APPLICATION_JSON)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + webToken())
                        .content("{\"targetType\":\"ANIME\",\"targetId\":7,\"status\":\"DOING\",\"userId\":2}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.status").value("DOING"))
                .andExpect(jsonPath("$.data.rating").value(8));
        mockMvc.perform(post(STATUS_PATH).contentType(MediaType.APPLICATION_JSON)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + webToken())
                        .content("{\"targetType\":\"ANIME\",\"targetId\":7,\"status\":null}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value(nullValue()))
                .andExpect(jsonPath("$.data.rating").value(nullValue()));

        verify(collectionService).saveStatus(1L, ANIME_7, "DOING");
        verify(collectionService).saveStatus(1L, ANIME_7, null);
    }

    @Test
    void shouldSaveAndClearRating() throws Exception {
        when(collectionService.saveRating(eq(1L), eq(ANIME_7), eq(9)))
                .thenReturn(new WebCollectionVO("DONE", 9));
        when(collectionService.saveRating(eq(1L), eq(ANIME_7), isNull()))
                .thenReturn(new WebCollectionVO("DONE", null));

        mockMvc.perform(post(RATING_PATH).contentType(MediaType.APPLICATION_JSON)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + webToken())
                        .content("{\"targetType\":\"ANIME\",\"targetId\":7,\"rating\":9}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("DONE"))
                .andExpect(jsonPath("$.data.rating").value(9));
        mockMvc.perform(post(RATING_PATH).contentType(MediaType.APPLICATION_JSON)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + webToken())
                        .content("{\"targetType\":\"ANIME\",\"targetId\":7,\"rating\":null}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("DONE"))
                .andExpect(jsonPath("$.data.rating").value(nullValue()));

        verify(collectionService).saveRating(1L, ANIME_7, 9);
        verify(collectionService).saveRating(1L, ANIME_7, null);
    }

    @Test
    void shouldSaveStatusAndRatingTogether() throws Exception {
        when(collectionService.save(1L, ANIME_7, "DONE", 8))
                .thenReturn(new WebCollectionVO("DONE", 8));
        when(collectionService.save(1L, ANIME_7, null, null))
                .thenReturn(new WebCollectionVO(null, null));

        mockMvc.perform(post(SAVE_PATH).contentType(MediaType.APPLICATION_JSON)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + webToken())
                        .content("{\"targetType\":\"ANIME\",\"targetId\":7,\"status\":\"DONE\",\"rating\":8}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("DONE"))
                .andExpect(jsonPath("$.data.rating").value(8));
        mockMvc.perform(post(SAVE_PATH).contentType(MediaType.APPLICATION_JSON)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + webToken())
                        .content("{\"targetType\":\"ANIME\",\"targetId\":7,\"status\":null,\"rating\":null}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value(nullValue()))
                .andExpect(jsonPath("$.data.rating").value(nullValue()));

        verify(collectionService).save(1L, ANIME_7, "DONE", 8);
        verify(collectionService).save(1L, ANIME_7, null, null);
    }

    @Test
    void shouldExposeRatingWithoutStatusRejection() throws Exception {
        when(collectionService.save(1L, ANIME_7, null, 8))
                .thenThrow(new BusinessException("取消收藏时不能提交评分"));

        mockMvc.perform(post(SAVE_PATH).contentType(MediaType.APPLICATION_JSON)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + webToken())
                        .content("{\"targetType\":\"ANIME\",\"targetId\":7,\"status\":null,\"rating\":8}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(500))
                .andExpect(jsonPath("$.message").value("取消收藏时不能提交评分"));

        verify(collectionService).save(1L, ANIME_7, null, 8);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{\"targetType\":\"ANIME\",\"targetId\":7}",
            "{\"targetType\":\"ANIME\",\"targetId\":7,\"status\":\"DONE\"}",
            "{\"targetType\":\"ANIME\",\"targetId\":7,\"rating\":8}"
    })
    void shouldRejectSaveWithoutBothFields(String body) throws Exception {
        mockMvc.perform(post(SAVE_PATH).contentType(MediaType.APPLICATION_JSON)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + webToken()).content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(500));

        verifyNoInteractions(collectionService);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{\"targetType\":\"ANIME\",\"targetId\":7}",
            "{\"targetType\":\"ANIME\",\"targetId\":7,\"status\":\"WATCH\"}",
            "{\"targetType\":\"ANIME\",\"targetId\":7,\"status\":\"done\"}",
            "{\"targetType\":\"ANIME\",\"targetId\":7,\"status\":1}",
            "{\"targetType\":\"ANIME\",\"targetId\":7,\"status\":true}"
    })
    void shouldRejectMissingOrInvalidStatus(String body) throws Exception {
        mockMvc.perform(post(STATUS_PATH).contentType(MediaType.APPLICATION_JSON)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + webToken()).content(body))
                .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(500));

        verifyNoInteractions(collectionService);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{\"targetType\":\"ANIME\",\"targetId\":7}",
            "{\"targetType\":\"ANIME\",\"targetId\":7,\"rating\":0}",
            "{\"targetType\":\"ANIME\",\"targetId\":7,\"rating\":11}",
            "{\"targetType\":\"ANIME\",\"targetId\":7,\"rating\":8.5}",
            "{\"targetType\":\"ANIME\",\"targetId\":7,\"rating\":\"8\"}",
            "{\"targetType\":\"ANIME\",\"targetId\":7,\"rating\":true}"
    })
    void shouldRejectMissingOrInvalidRating(String body) throws Exception {
        mockMvc.perform(post(RATING_PATH).contentType(MediaType.APPLICATION_JSON)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + webToken()).content(body))
                .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(500));

        verifyNoInteractions(collectionService);
    }

    @Test
    void shouldRejectMissingOrInvalidTarget() throws Exception {
        String token = webToken();
        mockMvc.perform(get(COLLECTION).header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(jsonPath("$.code").value(500))
                .andExpect(jsonPath("$.message").value("targetId 必须为有效的作品 ID"));
        mockMvc.perform(get(COLLECTION).param("targetType", "anime").param("targetId", "7")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(jsonPath("$.message").value("targetType 必须为 ANIME 或 BOOK"));
        mockMvc.perform(get(COLLECTION).param("targetType", "ANIME").param("targetId", "abc")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(jsonPath("$.message").value("targetId 必须为有效的作品 ID"));
        mockMvc.perform(get(COLLECTION).param("targetType", "ANIME").param("targetId", "0")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(jsonPath("$.message").value("targetId 必须为有效的作品 ID"));
        mockMvc.perform(post(STATUS_PATH).contentType(MediaType.APPLICATION_JSON)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .content("{\"targetType\":\"ANIME\",\"targetId\":\"7\",\"status\":\"WANT\"}"))
                .andExpect(jsonPath("$.message").value("targetId 必须为有效的作品 ID"));
        mockMvc.perform(post(STATUS_PATH).contentType(MediaType.APPLICATION_JSON)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .content("{\"targetType\":7,\"targetId\":7,\"status\":\"WANT\"}"))
                .andExpect(jsonPath("$.message").value("targetType 必须为 ANIME 或 BOOK"));

        verifyNoInteractions(collectionService);
    }

    @Test
    void shouldReturnBusinessErrorsForHiddenWorkAndRatingWithoutCollection() throws Exception {
        when(collectionService.get(1L, ANIME_7)).thenThrow(new BusinessException("作品不存在或未公开"));
        when(collectionService.saveRating(1L, ANIME_7, 8))
                .thenThrow(new BusinessException("请先收藏作品后再评分"));

        mockMvc.perform(get(COLLECTION).param("targetType", "ANIME").param("targetId", "7")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + webToken()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(500))
                .andExpect(jsonPath("$.message").value("作品不存在或未公开"));
        mockMvc.perform(post(RATING_PATH).contentType(MediaType.APPLICATION_JSON)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + webToken())
                        .content("{\"targetType\":\"ANIME\",\"targetId\":7,\"rating\":8}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(500))
                .andExpect(jsonPath("$.message").value("请先收藏作品后再评分"));
    }

    @Test
    void shouldServeRatingSummaryAnonymously() throws Exception {
        when(collectionService.ratingSummary(ANIME_7)).thenReturn(new WebRatingSummaryVO(
                new BigDecimal("8.3"), 3, List.of(0L, 0L, 0L, 0L, 0L, 0L, 0L, 2L, 1L, 0L)));

        mockMvc.perform(get(SUMMARY).param("targetType", "ANIME").param("targetId", "7"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.average").value(8.3))
                .andExpect(jsonPath("$.data.count").value(3))
                .andExpect(jsonPath("$.data.distribution.length()").value(10))
                .andExpect(jsonPath("$.data.distribution[7]").value(2))
                .andExpect(jsonPath("$.data.distribution[8]").value(1));

        verify(collectionService).ratingSummary(ANIME_7);
    }

    @Test
    void shouldServeEmptyRatingSummary() throws Exception {
        when(collectionService.ratingSummary(ANIME_7)).thenReturn(new WebRatingSummaryVO(
                null, 0, List.of(0L, 0L, 0L, 0L, 0L, 0L, 0L, 0L, 0L, 0L)));

        mockMvc.perform(get(SUMMARY).param("targetType", "ANIME").param("targetId", "7"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.average").value(nullValue()))
                .andExpect(jsonPath("$.data.count").value(0));
    }

    @Test
    void shouldValidateRatingSummaryTarget() throws Exception {
        mockMvc.perform(get(SUMMARY))
                .andExpect(jsonPath("$.code").value(500))
                .andExpect(jsonPath("$.message").value("targetId 必须为有效的作品 ID"));
        mockMvc.perform(get(SUMMARY).param("targetType", "MUSIC").param("targetId", "7"))
                .andExpect(jsonPath("$.message").value("targetType 必须为 ANIME 或 BOOK"));
        verifyNoInteractions(collectionService);
    }

    private String webToken() {
        return createToken("USER", "1", 0L, "acgbox-web");
    }

    private String createToken(String role, String subject, long version, String audience) {
        Instant now = Instant.now();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer("acgbox-admin")
                .audience(List.of(audience))
                .subject(subject)
                .issuedAt(now)
                .expiresAt(now.plusSeconds(600))
                .claim("role", role)
                .claim("token_version", version)
                .build();
        return jwtEncoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
                .getTokenValue();
    }

    @TestConfiguration
    @EnableWebMvc
    @EnableWebSecurity
    @Import({SecurityConfig.class, JwtConfig.class, AccountCollectionController.class,
            CatalogRatingController.class, GlobalExceptionHandler.class})
    static class TestConfig {
    }
}
