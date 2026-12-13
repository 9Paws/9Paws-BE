package com.ninepaws.backend.repositories;

import com.ninepaws.backend.entities.Category;
import com.ninepaws.backend.enums.TransactionType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface CategoryRepository extends JpaRepository<Category, UUID> {

  @Query(
      "SELECT c FROM Category c WHERE (c.user.id = :userId OR c.user IS NULL) AND c.type = :type")
  List<Category> findAllAvailableForUserAndType(
      @Param("userId") UUID userId, @Param("type") TransactionType type);

  List<Category> findByUserIdIsNull();

  @Query(
      """
      SELECT c FROM Category c
      WHERE (c.user.id = :userId OR c.user IS NULL)
        AND (:type IS NULL OR c.type = :type)
        AND (:isPopular IS NULL OR c.isPopular = :isPopular)
        AND (:keyword IS NULL OR :keyword = ''
             OR LOWER(c.name) LIKE LOWER(CONCAT('%', CAST(:keyword AS string), '%')) ESCAPE '\\'
             OR LOWER(COALESCE(c.groupName, '')) LIKE LOWER(CONCAT('%', CAST(:keyword AS string), '%')) ESCAPE '\\')
      ORDER BY c.isPopular DESC, CASE WHEN c.user IS NULL THEN 0 ELSE 1 END ASC, c.createdAt ASC, c.id ASC
      """)
  List<Category> searchAvailableForUser(
      @Param("userId") UUID userId,
      @Param("type") TransactionType type,
      @Param("isPopular") Boolean isPopular,
      @Param("keyword") String keyword);

  @Query("SELECT c FROM Category c WHERE c.id = :id AND (c.user.id = :userId OR c.user IS NULL)")
  Optional<Category> findAvailableByIdForUser(@Param("id") UUID id, @Param("userId") UUID userId);

  @Query(
      """
      SELECT CASE WHEN COUNT(c) > 0 THEN true ELSE false END
      FROM Category c
      WHERE (c.user.id = :userId OR c.user IS NULL)
        AND c.type = :type
        AND LOWER(TRIM(c.name)) = LOWER(TRIM(:name))
        AND (:excludeId IS NULL OR c.id <> :excludeId)
      """)
  boolean existsDuplicateNameForUserAndType(
      @Param("userId") UUID userId,
      @Param("name") String name,
      @Param("type") TransactionType type,
      @Param("excludeId") UUID excludeId);
}
