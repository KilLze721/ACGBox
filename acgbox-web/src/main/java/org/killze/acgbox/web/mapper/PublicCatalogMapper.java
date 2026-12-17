package org.killze.acgbox.web.mapper;

import org.killze.acgbox.mapper.CatalogSourceMapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import org.apache.ibatis.annotations.Param;
import org.killze.acgbox.dto.web.PublicCatalogPageDTO;
import org.killze.acgbox.entity.content.Tag;
import org.killze.acgbox.vo.web.PublicCatalogVO.Link;
import org.killze.acgbox.vo.web.PublicCatalogVO.Option;

import java.time.LocalDate;
import java.util.List;

/** 公开目录分页和关系摘要，表名只由固定的动画或书籍分支决定。 */
public interface PublicCatalogMapper extends CatalogSourceMapper {
    /** 搜索候选与数据库模糊匹配互斥；两者都为空表示不限制关键词。 */
    record Keyword(String pattern, String candidates) { }

    /** 仅查询公开作品，分页及计数使用同一份条件；个人收藏筛选复用同一个账号 ID。 */
    Page<WorkRow> selectPage(Page<WorkRow> page, @Param("anime") boolean anime,
                             @Param("filter") PublicCatalogPageDTO filter, @Param("keyword") Keyword pattern,
                             @Param("startDate") LocalDate startDate, @Param("endDate") LocalDate endDate,
                             @Param("userId") Long userId);

    /** 公开作品的年份集合，null 用于表示存在未知日期。 */
    List<Integer> selectYears(@Param("anime") boolean anime);

    /** 只读取当前类型公开作品实际使用的标签。 */
    List<Tag> selectFilterTags(@Param("anime") boolean anime);

    /** 按地区字典序列出当前类型公开作品实际使用的地区。 */
    List<Option> selectFilterRegions(@Param("anime") boolean anime);

    /** 按公开条件读取详情，隐藏与不存在时均无查询结果。 */
    WorkRow selectDetail(@Param("anime") boolean anime, @Param("id") Long id);

    /** 只读取公开作品 ID，供收藏和评分的可见性校验复用同一套公开条件。 */
    Long selectVisibleWorkId(@Param("anime") boolean anime, @Param("id") long id);

    /** 按作品类型读取同系列公开作品，新旧关联标识重复时只返回一条。 */
    List<RelatedRow> selectRelatedWorks(@Param("anime") boolean anime, @Param("seriesId") Long seriesId,
                                       @Param("excludeId") Long excludeId);

    /** 读取详情外链，顺序与录入顺序一致。 */
    List<Link> selectExternalLinks(@Param("type") String type, @Param("id") Long id);

    /** 目录和详情共用的公开查询投影；列表不会读取简介、系列和数量。 */
    record WorkRow(Long id, String name, String coverImageUrl, Long status, LocalDate workDate,
                   Long typeId, String typeName, Long adaptationTypeId, String adaptationTypeName,
                   Long regionId, String regionName, String description, Long seriesId, String seriesName,
                   Long episodeCount, Long volumeCount, Long chapterCount) { }

    /** 同系列查询只读取跳转和展示需要的字段。 */
    record RelatedRow(Long id, String name, String coverImageUrl, LocalDate workDate, Long typeId, String typeName) { }

}
