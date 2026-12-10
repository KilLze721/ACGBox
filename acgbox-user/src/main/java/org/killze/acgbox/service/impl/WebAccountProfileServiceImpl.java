package org.killze.acgbox.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import org.killze.acgbox.dto.web.WebAccountProfileDTO;
import org.killze.acgbox.entity.user.UserAccount;
import org.killze.acgbox.entity.user.UserProfile;
import org.killze.acgbox.exception.BusinessException;
import org.killze.acgbox.mapper.UserAccountMapper;
import org.killze.acgbox.mapper.UserProfileMapper;
import org.killze.acgbox.service.WebAccountProfileService;
import org.killze.acgbox.service.impl.ProfileAvatarStorage.UploadedAvatar;
import org.killze.acgbox.vo.web.WebAccountProfileVO;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

/** 读取和更新当前账号自己的显示资料，不改账号、安全状态或令牌。 */
@Service
public class WebAccountProfileServiceImpl implements WebAccountProfileService {
    private final UserAccountMapper accounts;
    private final UserProfileMapper profiles;
    private final ProfileAvatarStorage avatars;
    private final TransactionTemplate transaction;

    public WebAccountProfileServiceImpl(UserAccountMapper accounts, UserProfileMapper profiles,
                                        ProfileAvatarStorage avatars, PlatformTransactionManager manager) {
        this.accounts = accounts;
        this.profiles = profiles;
        this.avatars = avatars;
        this.transaction = new TransactionTemplate(manager);
    }

    /** 没有资料行时只返回默认值，不写数据库。 */
    @Override
    public WebAccountProfileVO get(Long userId, long version) {
        var account = activeAccount(userId, version, false);
        return view(account, profiles.selectById(userId));
    }

    /** 没有资料行的账号默认私密，读取不补建记录。 */
    @Override
    public boolean getCollectionVisibility(Long userId, long version) {
        activeAccount(userId, version, false);
        return Boolean.TRUE.equals(profiles.selectCollectionPublic(userId));
    }

    /** 锁定当前有效账号后原子保存开关，和修改资料使用同一并发规则。 */
    @Override
    public void saveCollectionVisibility(Long userId, long version, boolean collectionPublic) {
        transaction.executeWithoutResult(status -> {
            activeAccount(userId, version, true);
            profiles.saveCollectionPublic(userId, collectionPublic);
        });
    }

    /** 先上传新头像再写资料；数据库确认回滚时只回收本次新文件。 */
    @Override
    public WebAccountProfileVO save(Long userId, long version, WebAccountProfileDTO dto, MultipartFile avatar) {
        String nickname = text(dto.nickname(), "昵称", 20, true);
        String bio = text(dto.bio(), "简介", 160, false);
        String action = dto.avatarAction();
        UploadedAvatar uploaded = switch (action) {
            case "KEEP", "RESET" -> {
                if (avatar != null) throw new BusinessException("保留或恢复默认头像时不能上传文件");
                yield null;
            }
            case "REPLACE" -> {
                if (avatar == null) throw new BusinessException("更换头像时必须上传一个文件");
                yield avatars.upload(avatar);
            }
            default -> throw new BusinessException("avatarAction 必须为 KEEP、REPLACE 或 RESET");
        };
        boolean[] registered = {false};
        try {
            return transaction.execute(status -> {
                if (uploaded != null) {
                    TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                        @Override
                        public void afterCompletion(int outcome) {
                            // 事务状态不确定时保留新对象，防止删除实际已提交的头像。
                            if (outcome == STATUS_ROLLED_BACK) avatars.removeFailedUpload(uploaded);
                        }
                    });
                    registered[0] = true;
                }
                var account = activeAccount(userId, version, true);
                var profile = profiles.saveProfile(userId, nickname, bio, uploaded == null ? null : uploaded.url(), "KEEP".equals(action));
                return view(account, profile);
            });
        } catch (RuntimeException e) {
            if (uploaded != null && !registered[0]) avatars.removeFailedUpload(uploaded);
            throw e;
        }
    }

    /** 再检查账号状态；保存时锁定账号，防止上传期间会话已失效却仍写入。 */
    private UserAccount activeAccount(Long id, long version, boolean lock) {
        var query = new LambdaQueryWrapper<UserAccount>()
                .select(UserAccount::getUsername, UserAccount::getEmail, UserAccount::getEmailVerifiedAt)
                .eq(UserAccount::getId, id).eq(UserAccount::getEnabled, true).eq(UserAccount::getTokenVersion, version);
        if (lock) query.last("FOR UPDATE");
        UserAccount account = accounts.selectOne(query);
        if (account == null) throw new InvalidBearerTokenException("登录状态已失效，请重新登录");
        return account;
    }

    /** 按数据库字符计数；简介保留用户输入的内部换行。 */
    private String text(String input, String label, int max, boolean trim) {
        if (input.isBlank()) return null;
        String value = trim ? input.strip() : input;
        if (value.codePointCount(0, value.length()) > max) throw new BusinessException(label + "最多 " + max + " 个字符");
        if (value.indexOf(0) >= 0) throw new BusinessException(label + "含无效字符");
        return value;
    }

    private WebAccountProfileVO view(UserAccount account, UserProfile profile) {
        return new WebAccountProfileVO(account.getUsername(), profile == null ? null : profile.getNickname(),
                profile == null ? null : profile.getBio(), profile == null ? null : profile.getAvatarUrl(),
                maskEmail(account.getEmail()), account.getEmailVerifiedAt() != null);
    }

    /** 邮箱仅显示首字符与域名，不在本人资料接口泄露原地址。 */
    private String maskEmail(String email) {
        if (email == null || email.isBlank()) return null;
        int separator = email.lastIndexOf('@');
        if (separator <= 0 || separator == email.length() - 1) return "***";
        // 本地名只有一个字符时也不完整显示。
        int first = email.offsetByCodePoints(0, 1);
        return (first < separator ? email.substring(0, first) : "") + "***" + email.substring(separator);
    }
}
