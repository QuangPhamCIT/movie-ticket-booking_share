package com.movieticket.movieticket.service.impl;

import com.movieticket.movieticket.dto.GenreDto;
import com.movieticket.movieticket.entity.Genre;
import com.movieticket.movieticket.repository.GenreRepository;
import com.movieticket.movieticket.service.GenreService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Transactional
public class GenreServiceImpl implements GenreService {

    private final GenreRepository genreRepository;

    @Override
    public List<GenreDto> getAllGenres() {
        return genreRepository.findAll().stream()
                .map(this::convertToDto)
                .collect(Collectors.toList());
    }

    @Override
    public List<GenreDto> getActiveGenres() {
        return genreRepository.findAll().stream()
                .map(this::convertToDto)
                .collect(Collectors.toList());
    }

    @Override
    public GenreDto getGenreById(Long id) {
        Genre genre = genreRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("Genre not found with id: " + id));
        return convertToDto(genre);
    }

    @Override
    public GenreDto createGenre(GenreDto genreDto) {
        String name = normalizeName(genreDto);
        String description = normalizeDescription(genreDto);
        if (genreRepository.existsByName(name)) {
            throw new RuntimeException("Thể loại '" + name + "' đã tồn tại");
        }

        Genre genre = Genre.builder()
                .name(name)
                .description(description)
                .build();

        Genre saved = genreRepository.save(genre);
        return convertToDto(saved);
    }

    @Override
    public GenreDto updateGenre(Long id, GenreDto genreDto) {
        Genre genre = genreRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("Genre not found with id: " + id));
        String name = normalizeName(genreDto);
        String description = normalizeDescription(genreDto);

        // Check if name is being changed and already exists
        if (!genre.getName().equals(name) &&
                genreRepository.existsByName(name)) {
            throw new RuntimeException("Thể loại '" + name + "' đã tồn tại");
        }

        genre.setName(name);
        genre.setDescription(description);

        Genre updated = genreRepository.save(genre);
        return convertToDto(updated);
    }

    @Override
    public void deleteGenre(Long id) {
        if (!genreRepository.existsById(id)) {
            throw new RuntimeException("Genre not found with id: " + id);
        }

        // Note: You might want to check if any movies are using this genre
        // before allowing deletion, or handle it with cascade/set null

        genreRepository.deleteById(id);
    }

    private String normalizeName(GenreDto genreDto) {
        if (genreDto == null || genreDto.getName() == null || genreDto.getName().trim().isEmpty()) {
            throw new RuntimeException("Tên thể loại không được để trống");
        }
        String name = genreDto.getName().trim();
        if (name.length() > 50) {
            throw new RuntimeException("Tên thể loại không được vượt quá 50 ký tự");
        }
        return name;
    }

    private String normalizeDescription(GenreDto genreDto) {
        if (genreDto == null || genreDto.getDescription() == null) {
            return null;
        }
        String description = genreDto.getDescription().trim();
        if (description.length() > 200) {
            throw new RuntimeException("Mô tả thể loại không được vượt quá 200 ký tự");
        }
        return description.isEmpty() ? null : description;
    }

    private GenreDto convertToDto(Genre genre) {
        return GenreDto.builder()
                .id(genre.getId())
                .name(genre.getName())
                .description(genre.getDescription())
                .build();
    }
}
