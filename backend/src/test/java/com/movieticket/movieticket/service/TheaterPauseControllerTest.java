package com.movieticket.movieticket.service;

import com.movieticket.movieticket.controller.BookingFlowExceptionHandler;
import com.movieticket.movieticket.controller.TheaterController;
import com.movieticket.movieticket.dto.BookingFlowException;
import com.movieticket.movieticket.dto.TheaterDto;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class TheaterPauseControllerTest {
    @Test
    void pauseConflictReturnsWarningToAdmin() throws Exception {
        TheaterService service = mock(TheaterService.class);
        doThrow(new BookingFlowException(HttpStatus.CONFLICT, "Rạp còn suất chiếu chưa hoàn thành"))
                .when(service).updateTheater(eq(1L), any(TheaterDto.class));
        MockMvc mvc = MockMvcBuilders.standaloneSetup(new TheaterController(service))
                .setControllerAdvice(new BookingFlowExceptionHandler()).build();
        mvc.perform(put("/api/theaters/1").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"PAUSED\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("Rạp còn suất chiếu chưa hoàn thành"));
    }
}
