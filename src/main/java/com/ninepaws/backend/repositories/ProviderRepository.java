package com.ninepaws.backend.repositories;

import com.ninepaws.backend.entities.Provider;
import com.ninepaws.backend.enums.ProviderType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface ProviderRepository extends JpaRepository<Provider, UUID> {
  Optional<Provider> findByCode(String code);

  Optional<Provider> findFirstByBinCodeOrderByIdAsc(String binCode);

  @Query(
      """
      SELECT p FROM Provider p
      WHERE (:type IS NULL OR p.type = :type)
        AND (:vietqrOnly = false OR (p.binCode IS NOT NULL AND p.binCode <> ''))
        AND (:keyword IS NULL OR :keyword = ''
             OR LOWER(p.shortName) LIKE LOWER(CONCAT('%', CAST(:keyword AS string), '%')) ESCAPE '\\'
             OR LOWER(p.fullName) LIKE LOWER(CONCAT('%', CAST(:keyword AS string), '%')) ESCAPE '\\'
             OR LOWER(p.code) LIKE LOWER(CONCAT('%', CAST(:keyword AS string), '%')) ESCAPE '\\')
      ORDER BY p.id ASC
      """)
  List<Provider> searchProviders(
      @Param("type") ProviderType type,
      @Param("vietqrOnly") boolean vietqrOnly,
      @Param("keyword") String keyword);
}
