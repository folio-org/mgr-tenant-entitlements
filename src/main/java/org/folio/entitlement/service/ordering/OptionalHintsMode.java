package org.folio.entitlement.service.ordering;

/**
 * Mode of the optional-interface ordering hints.
 *
 * <ul>
 *   <li>{@link #OFF} ignores module {@code optional} interfaces, the ordering of earlier releases is used;</li>
 *   <li>{@link #SHADOW} computes the hinted ordering, executes the ordering of {@link #OFF} and logs the
 *   difference;</li>
 *   <li>{@link #ON} executes the ordering with hints.</li>
 * </ul>
 */
public enum OptionalHintsMode {
  OFF,
  SHADOW,
  ON
}
