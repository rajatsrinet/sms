package com.sms.common.web;

import java.util.List;

/** One page of a search result. */
public record PageResponse<T>(List<T> content, int pageNo, int pageSize, long totalElements, int totalPages) {

    public static <T> PageResponse<T> of(List<T> content, int pageNo, int pageSize, long totalElements) {
        int totalPages = pageSize <= 0 ? 0 : (int) Math.ceil((double) totalElements / pageSize);
        return new PageResponse<>(content, pageNo, pageSize, totalElements, totalPages);
    }
}
