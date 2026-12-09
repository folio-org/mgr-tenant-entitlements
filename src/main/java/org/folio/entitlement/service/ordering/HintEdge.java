package org.folio.entitlement.service.ordering;

import java.util.SortedSet;

/**
 * Candidate ordering edge: {@code consumerId} must be ordered after {@code providerId}.
 *
 * <p>Only {@code consumerId} and {@code providerId} take part in ordering and cycle checks. {@code interfaceIds}
 * lists the optional interfaces that produced the pair and is used for logging only.</p>
 *
 * @param consumerId   - node that declares the optional interface (module or application id)
 * @param providerId   - node that provides a compatible version of the interface (same id space)
 * @param interfaceIds - sorted ids of the optional interfaces that produced this pair
 */
public record HintEdge(String consumerId, String providerId, SortedSet<String> interfaceIds) {}
