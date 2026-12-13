package org.killze.acgbox.mapper;

import org.apache.ibatis.annotations.Param;
import java.time.LocalDate;
import java.util.List;

/** 公开作品按主键游标读取，每批同时查询关联名称。 */
public interface SearchIndexMapper extends CatalogSourceMapper {
    long countPublic(@Param("anime") boolean anime);

    List<Work> selectBatch(@Param("anime") boolean anime, @Param("after") long after);

    List<Name> selectNames(@Param("anime") boolean anime, @Param("ids") List<Long> ids);

    /** 仅查询搜索所需的公开字段。 */
    record Work(Long id, String title, String description, String coverImageUrl, String typeName, LocalDate workDate) {}

    /** 各类关联的统一投影。 */
    record Name(Long workId, String kind, String name) {}
}
