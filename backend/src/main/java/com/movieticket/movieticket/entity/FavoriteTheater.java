package com.movieticket.movieticket.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.OnDelete;
import org.hibernate.annotations.OnDeleteAction;

@Entity
@Table(name = "favorite_theaters", uniqueConstraints = @UniqueConstraint(columnNames = {"user_id", "theater_id"}))
@Getter
@Setter
@NoArgsConstructor
public class FavoriteTheater {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    @OnDelete(action = OnDeleteAction.CASCADE)
    private User user;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "theater_id", nullable = false)
    @OnDelete(action = OnDeleteAction.CASCADE)
    private Theater theater;

    public FavoriteTheater(User user, Theater theater) {
        this.user = user;
        this.theater = theater;
    }
}
