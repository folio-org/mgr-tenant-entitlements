package org.folio.entitlement.service.ordering;

/**
 * Hint edge that was not added to the ordering, with the reason.
 *
 * @param edge   - dropped candidate edge
 * @param reason - human readable reason
 */
public record DroppedHint(HintEdge edge, String reason) {}
