package org.killze.acgbox.dto.web;

import lombok.Data;
import lombok.EqualsAndHashCode;
import org.killze.acgbox.dto.common.PageDTO;

import java.util.List;

/** 公开目录只接受展示筛选项，不接收管理端可见性或评分参数。 */
@Data
@EqualsAndHashCode(callSuper = true)
public class PublicCatalogPageDTO extends PageDTO {
    private String keyword;
    private Long broadcastTypeId;
    private Long bookTypeId;
    private Long adaptationTypeId;
    /** 地区字典 ID；不传则不限制地区。 */
    private Long regionId;
    private Long status;
    private String year;
    private List<Long> tagIds;
    private String sortBy;
    private String sortDirection;
    /** 收藏筛选：ALL、COLLECTED、UNCOLLECTED；不传按 ALL。 */
    private String collectionFilter;
}
