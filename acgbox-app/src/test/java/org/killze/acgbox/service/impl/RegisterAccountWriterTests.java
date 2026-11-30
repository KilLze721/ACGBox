package org.killze.acgbox.service.impl;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.killze.acgbox.entity.user.UserAccount;
import org.killze.acgbox.exception.BusinessException;
import org.killze.acgbox.mapper.UserAccountMapper;
import org.mockito.InOrder;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 注册账号写入器测试：服务端固定字段、编号派生与邮箱复核顺序。
 */
class RegisterAccountWriterTests {

    private RegisterAccountWriter writer;
    private UserAccountMapper userAccountMapper;

    @BeforeEach
    void setUp() {
        TableInfoHelper.initTableInfo(
                new MapperBuilderAssistant(new MybatisConfiguration(), ""), UserAccount.class
        );
        userAccountMapper = mock(UserAccountMapper.class);
        writer = new RegisterAccountWriter();
        ReflectionTestUtils.setField(writer, "userAccountMapper", userAccountMapper);
        when(userAccountMapper.exists(any())).thenReturn(false);
        when(userAccountMapper.selectNextAccountId()).thenReturn(11L);
        when(userAccountMapper.insertRegisteredAccount(any())).thenReturn(1);
    }

    @Test
    void shouldCreateEnabledUserWithVerifiedEmailAndDerivedUsername() {
        UserAccount account = writer.createAccount("New@Example.com", "hash");

        assertEquals(11L, account.getId());
        assertEquals("box_0011", account.getUsername());
        assertEquals("New@Example.com", account.getEmail());
        assertEquals("hash", account.getPasswordHash());
        assertEquals("USER", account.getRole());
        assertTrue(account.getEnabled());
        assertNotNull(account.getEmailVerifiedAt());
        assertEquals(0L, account.getTokenVersion());
        assertNotNull(account.getCreatedAt());
        assertNotNull(account.getUpdatedAt());
        verify(userAccountMapper).insertRegisteredAccount(account);

        InOrder order = inOrder(userAccountMapper);
        order.verify(userAccountMapper).lockEmailForRegistration("New@Example.com");
        order.verify(userAccountMapper).exists(any());
        order.verify(userAccountMapper).selectNextAccountId();
        order.verify(userAccountMapper).insertRegisteredAccount(account);
    }

    @ParameterizedTest
    @CsvSource({"11,box_0011", "999,box_0999", "10000,box_10000", "123456789,box_123456789"})
    void shouldDeriveUsernameWithAtLeastFourDigitsWithoutTruncation(long id, String username) {
        assertEquals(username, RegisterAccountWriter.formatUsername(id));
    }

    @Test
    void shouldLockAndRecheckTheSameExactEmail() {
        when(userAccountMapper.exists(any())).thenAnswer(invocation -> {
            LambdaQueryWrapper<UserAccount> query = invocation.getArgument(0);
            assertFalse(query.getSqlSegment().contains("lower(email)"));
            assertEquals("Case-Test@example.com", query.getParamNameValuePairs().get("MPGENVAL1"));
            return false;
        });

        writer.createAccount("Case-Test@example.com", "hash");

        verify(userAccountMapper).lockEmailForRegistration("Case-Test@example.com");
    }

    @Test
    void shouldRejectExistingEmailBeforeAllocatingId() {
        when(userAccountMapper.exists(any())).thenReturn(true);

        BusinessException exception = assertThrows(
                BusinessException.class, () -> writer.createAccount("New@Example.com", "hash")
        );

        assertEquals("该邮箱已注册，请直接登录", exception.getMessage());
        verify(userAccountMapper).lockEmailForRegistration("New@Example.com");
        verify(userAccountMapper, never()).selectNextAccountId();
        verify(userAccountMapper, never()).insertRegisteredAccount(any());
    }
}
