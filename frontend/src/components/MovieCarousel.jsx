import React, { useState, useEffect, useRef, useCallback } from 'react';
import { useNavigate } from 'react-router-dom';
import './MovieCarousel.css';

const getVisibleCount = () => {
    if (window.innerWidth <= 480) return 1;
    if (window.innerWidth <= 768) return 2;
    if (window.innerWidth <= 1024) return 3;
    if (window.innerWidth <= 1400) return 4;
    return 5;
};

const MovieCarousel = ({ movies, title }) => {
    const [visibleCount, setVisibleCount] = useState(getVisibleCount);

    useEffect(() => {
        const handleResize = () => setVisibleCount(getVisibleCount());
        window.addEventListener('resize', handleResize);
        return () => window.removeEventListener('resize', handleResize);
    }, []);

    if (!movies || movies.length === 0) return null;
    const needsCarousel = movies.length > visibleCount;
    return <MovieCarouselTrack key={`${movies.length}-${needsCarousel}`} movies={movies} title={title}
        visibleCount={visibleCount} needsCarousel={needsCarousel} />;
};

const MovieCarouselTrack = ({ movies, title, visibleCount, needsCarousel }) => {
    const navigate = useNavigate();
    const [currentIndex, setCurrentIndex] = useState(() => needsCarousel ? movies.length : 0);
    const [isTransitioning, setIsTransitioning] = useState(true);
    const movingRef = useRef(false);
    const transitionTimer = useRef(null);

    const getStatusLabel = (status) => {
        const statusMap = {
            'NOW_SHOWING': 'Đang chiếu',
            'COMING_SOON': 'Sắp chiếu',
            'ENDED': 'Đã rời rạp'
        };
        return statusMap[status] || status;
    };

    const getStatusClass = (status) => {
        const classMap = {
            'NOW_SHOWING': 'status-now-showing',
            'COMING_SOON': 'status-coming-soon',
            'ENDED': 'status-ended'
        };
        return classMap[status] || 'status-default';
    };

    const handleBookTicket = (movieId, event) => {
        event.stopPropagation();
        const userInfo = localStorage.getItem('userInfo');

        if (!userInfo) {
            navigate('/login');
        } else {
            navigate(`/booking/${movieId}`);
        }
    };

    // Create infinite loop by cloning movies
    const extendedMovies = needsCarousel ? [...movies, ...movies, ...movies] : movies;

    useEffect(() => () => clearTimeout(transitionTimer.current), []);

    const moveTo = useCallback((index) => {
        if (!needsCarousel || movingRef.current || !isTransitioning || index === currentIndex) return;
        movingRef.current = true;
        setCurrentIndex(index);
        transitionTimer.current = setTimeout(() => {
            if (index < movies.length || index >= movies.length * 2) {
                setIsTransitioning(false);
                setCurrentIndex(movies.length + ((index % movies.length) + movies.length) % movies.length);
                transitionTimer.current = setTimeout(() => {
                    setIsTransitioning(true);
                    movingRef.current = false;
                }, 50);
            } else {
                movingRef.current = false;
            }
        }, 500);
    }, [currentIndex, isTransitioning, movies.length, needsCarousel]);

    useEffect(() => {
        if (!needsCarousel) return;
        const interval = setInterval(() => moveTo(currentIndex + 1), 3000);
        return () => clearInterval(interval);
    }, [currentIndex, moveTo, needsCarousel]);

    const handlePrevious = () => {
        moveTo(currentIndex - 1);
    };

    const handleNext = () => {
        moveTo(currentIndex + 1);
    };

    const handleDotClick = (index) => {
        moveTo(movies.length + index);
    };

    return (
        <div className="movie-carousel-section">
            <h2 className="carousel-title">
                <span className="title-emoji">{title.split(' ')[0]}</span>
                <span className="title-text">{title.split(' ').slice(1).join(' ')}</span>
            </h2>
            <div className={`carousel-container${needsCarousel ? ' carousel-container-with-controls' : ''}`}>
                {needsCarousel && (
                    <button type="button" className="carousel-btn carousel-btn-prev" onClick={handlePrevious} aria-label={`Phim trước - ${title}`}>
                        ‹
                    </button>
                )}

                <div className="carousel-content">
                    <div
                        className="carousel-track"
                        style={{
                            '--carousel-card-width': `calc(${100 / visibleCount}% - ${20 * (visibleCount - 1) / visibleCount}px)`,
                            transform: `translateX(calc(-${currentIndex * 100 / visibleCount}% - ${currentIndex * 20 / visibleCount}px))`,
                            transition: isTransitioning ? 'transform 0.5s ease-in-out' : 'none'
                        }}
                    >
                        {extendedMovies.map((movie, index) => (
                            <div
                                key={`${movie.id}-${index}`}
                                className="carousel-movie-card"
                            >
                                <div className="carousel-movie-image-container">
                                    <img
                                        src={movie.imageUrl || 'https://via.placeholder.com/300x450/ccc/666?text=No+Image'}
                                        alt={movie.title}
                                        className="carousel-movie-image"
                                        onError={(e) => {
                                            e.target.src = 'https://via.placeholder.com/300x450/ccc/666?text=No+Image';
                                        }}
                                    />
                                    {movie.status && (
                                        <span className={`carousel-status ${getStatusClass(movie.status)}`}>
                                            {getStatusLabel(movie.status)}
                                        </span>
                                    )}
                                    <span className="carousel-age-rating">{movie.ageRating || '13+'}</span>

                                    {/* Thumbnail Preview Overlay */}
                                    <div className="carousel-preview-overlay">
                                        <div className="carousel-preview-content">
                                            <h4 className="carousel-preview-title">{movie.title}</h4>

                                            <div className="carousel-preview-info-row">
                                                <span className="carousel-preview-label">🎬 Độ tuổi:</span>
                                                <span className="carousel-preview-value">{movie.ageRating || 'N/A'}</span>
                                            </div>

                                            <div className="carousel-preview-info-row">
                                                <span className="carousel-preview-label">⏱️ Thời lượng:</span>
                                                <span className="carousel-preview-value">{movie.duration ? `${movie.duration} phút` : 'N/A'}</span>
                                            </div>

                                            {movie.genre && (
                                                <div className="carousel-preview-info-row">
                                                    <span className="carousel-preview-label">🎭 Thể loại:</span>
                                                    <span className="carousel-preview-value">{movie.genre}</span>
                                                </div>
                                            )}

                                            {movie.releaseDate && (
                                                <div className="carousel-preview-info-row">
                                                    <span className="carousel-preview-label">📅 Khởi chiếu:</span>
                                                    <span className="carousel-preview-value">
                                                        {new Date(movie.releaseDate).toLocaleDateString('vi-VN')}
                                                    </span>
                                                </div>
                                            )}
                                            {movie.description && (
                                                <div className="carousel-preview-description">
                                                    <p className="carousel-preview-label">📖 Nội dung:</p>
                                                    <p className="carousel-preview-desc-text">
                                                        {movie.description.length > 120
                                                            ? `${movie.description.substring(0, 120)}...`
                                                            : movie.description}
                                                    </p>
                                                </div>
                                            )}
                                        </div>
                                    </div>
                                </div>

                                <div className="carousel-movie-info">
                                    <h3 className="carousel-movie-title">{movie.title}</h3>
                                    {movie.status === 'COMING_SOON' && movie.hasShowtimes === false && (
                                        <div className="carousel-release-date">Chưa có lịch chiếu</div>
                                    )}
                                    {movie.releaseDate && (
                                        <div className="carousel-release-date">
                                            Khởi chiếu: {new Date(movie.releaseDate).toLocaleDateString('vi-VN')}
                                        </div>
                                    )}
                                    {movie.genre && (
                                        <div className="carousel-movie-genres">
                                            {movie.genre.split(',').map((genre, index) => (
                                                <span key={index} className="carousel-genre-badge">
                                                    {genre.trim()}
                                                </span>
                                            ))}
                                        </div>
                                    )}
                                </div>
                                <button
                                    className="carousel-book-btn"
                                    disabled={movie.status === 'COMING_SOON' && movie.hasShowtimes === false}
                                    onClick={(e) => handleBookTicket(movie.id, e)}
                                >
                                    Đặt vé
                                </button>
                            </div>
                        ))}
                    </div>
                </div>

                {needsCarousel && (
                    <button type="button" className="carousel-btn carousel-btn-next" onClick={handleNext} aria-label={`Phim tiếp theo - ${title}`}>
                        ›
                    </button>
                )}
            </div>

            {/* Dots indicator - only show if carousel is needed */}
            {needsCarousel && (
                <div className="carousel-dots">
                    {movies.map((_, index) => {
                        const actualIndex = currentIndex % movies.length;
                        return (
                            <button
                                type="button"
                                key={index}
                                className={`carousel-dot ${index === actualIndex ? 'active' : ''}`}
                                aria-label={`Phim ${index + 1} - ${title}`}
                                aria-current={index === actualIndex ? 'true' : undefined}
                                onClick={() => handleDotClick(index)}
                            />
                        );
                    })}
                </div>
            )}
        </div>
    );
};

export default MovieCarousel;
