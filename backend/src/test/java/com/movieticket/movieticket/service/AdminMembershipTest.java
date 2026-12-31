package com.movieticket.movieticket.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.movieticket.movieticket.controller.AdminController;
import com.movieticket.movieticket.entity.User;
import com.movieticket.movieticket.repository.*;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;

class AdminMembershipTest {
    @Test
    void cannotManuallyAssignMembershipToAdmin() {
        UserRepository users = mock(UserRepository.class);
        MembershipTierRepository tiers = mock(MembershipTierRepository.class);
        AdminController controller = new AdminController(mock(MovieService.class), mock(TheaterService.class),
                mock(ShowtimeService.class), mock(GenreService.class), users, mock(BookingRepository.class),
                mock(MovieRepository.class), mock(TheaterRepository.class), mock(ShowtimeRepository.class),
                mock(CinemaRoomRepository.class), tiers, new ObjectMapper());
        User admin = new User();
        admin.setRole(User.Role.ADMIN);
        admin.setMembershipLevel(User.MembershipLevel.GOLD);
        when(users.findById(1L)).thenReturn(Optional.of(admin));

        assertEquals(HttpStatus.BAD_REQUEST, controller.updateUserMembership(1L, "PLATINUM").getStatusCode());
        assertEquals(User.MembershipLevel.GOLD, admin.getMembershipLevel());
        verify(users, never()).save(any(User.class));
        verifyNoInteractions(tiers);
    }
}
