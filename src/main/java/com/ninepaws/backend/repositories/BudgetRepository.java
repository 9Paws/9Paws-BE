package com.ninepaws.backend.repositories;

import com.ninepaws.backend.entities.Budget;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface BudgetRepository extends JpaRepository<Budget, UUID> {

  List<Budget> findByUserIdAndMonthAndYear(UUID userId, int month, int year);

  Optional<Budget> findByUserIdAndCategoryIdAndMonthAndYear(
      UUID userId, UUID categoryId, int month, int year);

  Optional<Budget> findByUserIdAndCategoryIsNullAndMonthAndYear(UUID userId, int month, int year);

  @Query(
      """
      SELECT b FROM Budget b
      LEFT JOIN FETCH b.category c
      WHERE b.user.id = :userId
        AND b.month = :month
        AND b.year = :year
      """)
  List<Budget> findByUserIdAndMonthAndYearWithCategory(
      @Param("userId") UUID userId, @Param("month") int month, @Param("year") int year);

  @Query(
      """
      SELECT b FROM Budget b
      LEFT JOIN FETCH b.category c
      WHERE b.id = :id
        AND b.user.id = :userId
      """)
  Optional<Budget> findByIdAndUserIdWithCategory(
      @Param("id") UUID id, @Param("userId") UUID userId);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("SELECT b FROM Budget b WHERE b.id = :id AND b.user.id = :userId")
  Optional<Budget> findByIdAndUserIdForUpdate(@Param("id") UUID id, @Param("userId") UUID userId);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("SELECT b FROM Budget b WHERE b.id = :id")
  Optional<Budget> findByIdForUpdate(@Param("id") UUID id);

  @Query(
      """
      SELECT b.id FROM Budget b
      WHERE b.user.id = :userId
        AND b.month = :month
        AND b.year = :year
        AND (b.category IS NULL OR b.category.id IN :categoryIds)
      """)
  List<UUID> findAffectedBudgetIds(
      @Param("userId") UUID userId,
      @Param("month") int month,
      @Param("year") int year,
      @Param("categoryIds") Set<UUID> categoryIds);

  @Query(
      """
      SELECT b.id FROM Budget b
      WHERE b.user.id = :userId
        AND b.month = :month
        AND b.year = :year
        AND b.category IS NULL
      """)
  List<UUID> findTotalBudgetIds(
      @Param("userId") UUID userId, @Param("month") int month, @Param("year") int year);

  @Query(
      """
      SELECT CASE WHEN COUNT(b) > 0 THEN true ELSE false END
      FROM Budget b
      WHERE b.user.id = :userId
        AND b.month = :month
        AND b.year = :year
        AND ((:categoryId IS NULL AND b.category IS NULL)
             OR (:categoryId IS NOT NULL AND b.category.id = :categoryId))
      """)
  boolean existsDuplicateBudget(
      @Param("userId") UUID userId,
      @Param("categoryId") UUID categoryId,
      @Param("month") int month,
      @Param("year") int year);
}
