package com.navan.travel.dto;

import java.util.List;
import java.util.function.Function;

/** {@code nextCursor} is null on the last page. */
public record PageResponse<T>(List<T> items, String nextCursor) {

    /** @param rows up to {@code limit + 1} rows; the extra one only signals that another page exists */
    public static <E, T> PageResponse<T> of(List<E> rows, int limit, Function<E, T> toItem,
                                            Function<E, PageCursor> toCursor) {
        boolean hasMore = rows.size() > limit;
        List<E> page = hasMore ? rows.subList(0, limit) : rows;
        return new PageResponse<>(page.stream().map(toItem).toList(),
                hasMore ? toCursor.apply(page.getLast()).encode() : null);
    }
}
