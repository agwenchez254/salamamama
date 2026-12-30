package app.hms.shared.web;

import java.util.List;
import java.util.function.Function;
import org.springframework.data.domain.Page;

/** Stable server-driven pagination envelope (page is 0-based). */
public record PageResponse<T>(List<T> items, int page, int size, long totalItems, int totalPages, String sort) {
    public static <E, T> PageResponse<T> of(Page<E> p, Function<E, T> map) {
        return new PageResponse<>(p.getContent().stream().map(map).toList(), p.getNumber(), p.getSize(),
                p.getTotalElements(), p.getTotalPages(), p.getSort().isSorted() ? p.getSort().toString() : null);
    }
}
