package com.kipegg.api.common;

import java.util.List;

/** Cursor-paginated response envelope matching OpenAPI *Page schemas. */
public record CursorPage<T>(List<T> items, String nextCursor) {

  public CursorPage {
    items = items == null ? List.of() : List.copyOf(items);
  }
}
