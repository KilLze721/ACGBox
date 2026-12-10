package org.killze.acgbox.web.service;

import org.killze.acgbox.dto.web.PublicCatalogPageDTO;
import org.killze.acgbox.vo.common.PageVO;
import org.killze.acgbox.vo.web.PublicCatalogVO.Anime;
import org.killze.acgbox.vo.web.PublicCatalogVO.AnimeDetail;
import org.killze.acgbox.vo.web.PublicCatalogVO.AnimeFilters;
import org.killze.acgbox.vo.web.PublicCatalogVO.Book;
import org.killze.acgbox.vo.web.PublicCatalogVO.BookDetail;
import org.killze.acgbox.vo.web.PublicCatalogVO.BookFilters;

/** 公开站动画和书籍目录、详情与筛选项。 */
public interface PublicCatalogService {

    PageVO<Anime> pageAnime(PublicCatalogPageDTO dto);

    PageVO<Anime> pageAnime(PublicCatalogPageDTO dto, Long userId);

    PageVO<Book> pageBook(PublicCatalogPageDTO dto);

    PageVO<Book> pageBook(PublicCatalogPageDTO dto, Long userId);

    AnimeDetail detailAnime(Long id);

    BookDetail detailBook(Long id);

    AnimeFilters animeFilters();

    BookFilters bookFilters();
}
