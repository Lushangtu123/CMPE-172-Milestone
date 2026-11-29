package com.example.tutorconnect.dto;

import java.util.List;

/** Serializable so it can be stored in the Redis availability cache. */
public record SlotPage(List<SlotDto> items, int page, int size, long total)
    implements java.io.Serializable {
  public boolean hasNext() {
    return (long) (page + 1) * size < total;
  }
}
