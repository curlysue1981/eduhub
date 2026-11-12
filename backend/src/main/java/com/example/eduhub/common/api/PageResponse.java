package com.example.eduhub.common.api;

import java.util.List;
import java.util.function.Function;
import org.springframework.data.domain.Page;

/**
 * 페이지 응답. Spring Data {@link Page}를 그대로 내보내지 않고 필요한 필드만 담는다.
 *
 * @param content 현재 페이지의 항목
 * @param page 현재 페이지 번호 (0부터 시작)
 * @param size 페이지 크기
 * @param totalElements 전체 항목 수
 */
public record PageResponse<T>(List<T> content, int page, int size, long totalElements) {

  /** {@link Page}의 항목을 {@code mapper}로 바꿔 페이지 응답을 만든다. */
  public static <E, T> PageResponse<T> from(Page<E> page, Function<E, T> mapper) {
    return new PageResponse<>(
        page.getContent().stream().map(mapper).toList(),
        page.getNumber(),
        page.getSize(),
        page.getTotalElements());
  }
}
