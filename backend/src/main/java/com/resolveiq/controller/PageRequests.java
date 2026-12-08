package com.resolveiq.controller;

import com.resolveiq.exception.InvalidRequestException;
import java.util.Map;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

/** Builds page requests from query parameters, accepting only known sort fields. */
final class PageRequests {

    static final int MAX_SIZE = 100;

    private PageRequests() {
    }

    /** {@code sort} looks like "createdAt,desc"; {@code fields} maps API names to entity properties. */
    static Pageable of(int page, int size, String sort, Map<String, String> fields) {
        String[] parts = sort.split(",", 2);
        String property = fields.get(parts[0]);
        if (property == null) {
            throw new InvalidRequestException("Cannot sort by '%s'. Use one of %s".formatted(parts[0], fields.keySet()));
        }
        Sort.Direction direction = parts.length > 1 && parts[1].equalsIgnoreCase("desc")
                ? Sort.Direction.DESC : Sort.Direction.ASC;
        // The id makes the order total, so rows with equal values cannot jump between pages.
        return PageRequest.of(page, size, Sort.by(direction, property).and(Sort.by("id")));
    }
}
