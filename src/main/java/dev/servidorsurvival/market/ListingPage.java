package dev.servidorsurvival.market;

import java.util.List;

public record ListingPage(List<Listing> listings, int page, int pageCount) {
}
