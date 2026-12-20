package com.neonescape.dto;

import java.util.List;

/** Small, stable pagination wrapper used by the leaderboard endpoint. */
public record PageResponse<T>(List<T> content, int page, int size,
                              long totalElements, int totalPages) {
}
