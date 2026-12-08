package org.folio.entitlement.repository;

import java.util.Collection;
import java.util.List;
import org.folio.entitlement.domain.entity.PlatformApplicationDependencyEntity;
import org.folio.entitlement.domain.entity.key.PlatformApplicationDependencyKey;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface PlatformApplicationDependencyRepository
  extends JpaRepository<PlatformApplicationDependencyEntity, PlatformApplicationDependencyKey> {

  List<PlatformApplicationDependencyEntity> findByParentNameIn(List<String> parentNames);

  /**
   * Finds required platform application dependencies for the given parent names.
   * A dependency is required when {@code optional} is {@code false} or {@code null}.
   */
  @Query("SELECT e FROM PlatformApplicationDependencyEntity e "
    + "WHERE e.parentName IN :parentNames AND (e.optional IS NULL OR e.optional = false)")
  List<PlatformApplicationDependencyEntity> findRequiredByParentNameIn(
    @Param("parentNames") Collection<String> parentNames);
}
