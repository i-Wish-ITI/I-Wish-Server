package com.iwish.server.model;

import java.math.BigDecimal;

/** One row of catalog_items. id is 0 for an item that has not been saved yet. */
public record CatalogEntry(int id, String name, String description, String category, BigDecimal price,
                           String imagePath) {
}
