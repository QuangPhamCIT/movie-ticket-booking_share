package com.movieticket.movieticket.repository;

import com.movieticket.movieticket.entity.FavoriteTheater;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface FavoriteTheaterRepository extends JpaRepository<FavoriteTheater, Long> {
    @Query("select f.theater.id from FavoriteTheater f where f.user.username = :username")
    List<Long> findTheaterIdsByUsername(@Param("username") String username);

    Optional<FavoriteTheater> findByUserIdAndTheaterId(Long userId, Long theaterId);
}
