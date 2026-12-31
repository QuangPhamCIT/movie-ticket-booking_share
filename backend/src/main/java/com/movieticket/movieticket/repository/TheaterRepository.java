package com.movieticket.movieticket.repository;

import com.movieticket.movieticket.entity.Theater;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface TheaterRepository extends JpaRepository<Theater, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from Theater t where t.id = :id")
    Optional<Theater> lockById(@Param("id") Long id);

    List<Theater> findByNameContainingIgnoreCase(String name);

    List<Theater> findByCityContainingIgnoreCase(String city);

    boolean existsByName(String name);
}
