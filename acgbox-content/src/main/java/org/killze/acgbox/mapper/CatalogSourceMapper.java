package org.killze.acgbox.mapper;

import org.apache.ibatis.annotations.Param;
import java.util.List;

/** 公开目录和索引共同使用的批量关系查询。 */
public interface CatalogSourceMapper {
    /** 按当前页作品 ID 批量读取人员摘要。 */
    List<RelationRow> selectPersons(@Param("type") String type, @Param("ids") List<Long> ids);

    /** 按当前页作品 ID 批量读取公司摘要。 */
    List<RelationRow> selectCompanies(@Param("type") String type, @Param("ids") List<Long> ids);

    /** 关系查询内部投影，按作品归组后转换为人物或公司响应。 */
    record RelationRow(Long workId, Long id, String name, String role) { }
}
