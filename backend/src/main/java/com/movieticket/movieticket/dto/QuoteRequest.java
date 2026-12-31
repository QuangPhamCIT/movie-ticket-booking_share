package com.movieticket.movieticket.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import lombok.Data;
import java.util.List;

@Data
public class QuoteRequest {
    private String holdId;
    @NotEmpty
    @Valid
    private List<@NotNull QuoteItem> items;
}
