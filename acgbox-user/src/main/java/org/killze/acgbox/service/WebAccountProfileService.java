package org.killze.acgbox.service;

import org.killze.acgbox.dto.web.WebAccountProfileDTO;
import org.killze.acgbox.vo.web.WebAccountProfileVO;
import org.springframework.web.multipart.MultipartFile;

/** 公开站当前账号资料与收藏可见性。 */
public interface WebAccountProfileService {

    WebAccountProfileVO get(Long userId, long version);

    boolean getCollectionVisibility(Long userId, long version);

    void saveCollectionVisibility(Long userId, long version, boolean collectionPublic);

    WebAccountProfileVO save(Long userId, long version, WebAccountProfileDTO dto, MultipartFile avatar);
}
