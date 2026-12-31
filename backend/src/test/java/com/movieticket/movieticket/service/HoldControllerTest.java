package com.movieticket.movieticket.service;

import com.movieticket.movieticket.controller.BookingFlowExceptionHandler;
import com.movieticket.movieticket.controller.HoldController;
import com.movieticket.movieticket.dto.BookingFlowException;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import java.util.List;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class HoldControllerTest {
    @Test
    void conflictResponseContainsSeatNumbers() throws Exception {
        HoldService service = mock(HoldService.class);
        when(service.create(eq(1L), any(), eq("user")))
                .thenThrow(new BookingFlowException(HttpStatus.CONFLICT, "Ghế đã được giữ", List.of("A1")));
        MockMvc mvc = MockMvcBuilders.standaloneSetup(new HoldController(service))
                .setControllerAdvice(new BookingFlowExceptionHandler()).build();
        mvc.perform(post("/api/showtimes/1/holds")
                        .principal(new UsernamePasswordAuthenticationToken("user", ""))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"seatNumbers\":[\"A1\"]}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.data.conflictingSeats[0]").value("A1"));
    }
}
