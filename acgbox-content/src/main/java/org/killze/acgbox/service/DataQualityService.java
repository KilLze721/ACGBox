package org.killze.acgbox.service;

import org.killze.acgbox.dto.content.DataQualityPageDTO;
import org.killze.acgbox.vo.content.DataQualityPageVO;

/** 内容资料质量检查接口。 */
public interface DataQualityService {

    /** 按筛选条件实时读取并组装一页检查结果。 */
    DataQualityPageVO pageDataQuality(DataQualityPageDTO dto);
}
