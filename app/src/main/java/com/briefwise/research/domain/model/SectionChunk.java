package com.briefwise.research.domain.model;

import com.briefwise.shared.domain.model.Ticker;
import java.util.UUID;

/**
 * A stored chunk of one section, as the anchor resolver needs it: id, the filing company (anchors of one company are
 * alternatives, ADR 0034 update), position and text (without header).
 */
public record SectionChunk(UUID id, Ticker ticker, int ordinal, String text) {
}
