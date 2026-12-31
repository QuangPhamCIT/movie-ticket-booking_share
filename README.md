# 🎬 Movie Ticket Booking System

> Full-stack web application for booking movie tickets - PTIT 2025

## 📋 Tổng quan

Hệ thống đặt vé xem phim trực tuyến được xây dựng với Spring Boot (Backend) và React (Frontend).

## 🛠️ Công nghệ sử dụng

### Backend
- **Framework:** Spring Boot 3.5.7
- **Language:** Java 17
- **Database:** MySQL
- **ORM:** Spring Data JPA (Hibernate)
- **Security:** Spring Security + JWT
- **Build Tool:** Maven

### Frontend
- **Framework:** React 18
- **Language:** JavaScript/TypeScript
- **Build Tool:** Vite
- **UI Library:** TailwindCSS / Material-UI (tùy chọn)
- **State Management:** React Context / Redux Toolkit
- **HTTP Client:** Axios

## 📁 Cấu trúc dự án

```
movie-ticket-booking/
├── backend/                    # Spring Boot API
│   ├── src/
│   │   ├── main/
│   │   │   ├── java/
│   │   │   │   └── com/movieticket/movieticket/
│   │   │   │       ├── config/          # Security, CORS, JWT config
│   │   │   │       ├── controller/      # REST API endpoints
│   │   │   │       ├── dto/             # Data Transfer Objects
│   │   │   │       ├── entity/          # JPA Entities
│   │   │   │       ├── repository/      # Database repositories
│   │   │   │       ├── service/         # Business logic
│   │   │   │       └── security/        # JWT, Authentication
│   │   │   └── resources/
│   │   │       └── application.properties
│   │   └── test/
│   └── pom.xml
│
├── frontend/                   # React Application
│   ├── src/
│   │   ├── components/         # Reusable components
│   │   ├── pages/              # Page components
│   │   ├── services/           # API service calls
│   │   ├── context/            # React Context
│   │   ├── utils/              # Helper functions
│   │   └── App.jsx
│   └── package.json
│
├── .gitignore
└── README.md
```

## 🚀 Hướng dẫn cài đặt

### Yêu cầu hệ thống
- Java 17 hoặc cao hơn
- Node.js 18+ và npm/yarn
- MySQL 8.0+
- Git

### 1️⃣ Clone repository

```bash
git clone <repository-url>
cd movie-ticket-booking
```

### 2️⃣ Setup Backend

```bash
cd backend

# Cấu hình database trong application.properties
# Tạo database: movieticket_db

# Chạy ứng dụng
./mvnw spring-boot:run

# Hoặc sử dụng IDE (IntelliJ IDEA, VS Code)
```

**Backend sẽ chạy tại:** `http://localhost:8080`

**API Documentation (Swagger):** `http://localhost:8080/swagger-ui.html`

### 3️⃣ Setup Frontend

```bash
cd frontend

# Cài đặt dependencies
npm install

# Cấu hình API URL trong file .env
# VITE_API_BASE_URL=http://localhost:8080/api

# Chạy development server
npm run dev
```

**Frontend sẽ chạy tại:** `http://localhost:3000`

## 📡 API Endpoints

### Authentication
- `POST /api/auth/register` - Đăng ký tài khoản
- `POST /api/auth/login` - Đăng nhập
- `POST /api/auth/logout` - Đăng xuất

### Movies
- `GET /api/movies` - Danh sách phim
- `GET /api/movies/{id}` - Chi tiết phim
- `POST /api/movies` - Thêm phim (Admin)
- `PUT /api/movies/{id}` - Cập nhật phim (Admin)
- `DELETE /api/movies/{id}` - Xóa phim (Admin)

### Bookings
- `POST /api/bookings` - Đặt vé
- `GET /api/bookings/user/{userId}` - Lịch sử đặt vé
- `GET /api/bookings/{id}` - Chi tiết đơn đặt vé

## 🔐 Authentication Flow

1. User đăng ký/đăng nhập
2. Backend trả về JWT token
3. Frontend lưu token vào localStorage
4. Mọi request sau đó gửi kèm header: `Authorization: Bearer <token>`

## 🧪 Testing

### Giữ ghế và báo giá

- Đặt `VITE_API_BASE_URL` ở frontend nếu backend không ở `http://localhost:8080`
  (chỉ ghi địa chỉ gốc, không thêm `/api`).
- Đăng nhập và gửi JWT Bearer khi gọi các API mới:
  1. `POST /api/showtimes/{id}/holds` với
     `{"seatNumbers":["A1","A2"],"ticketTypes":{"A1":"ADULT","A2":"CHILD"}}`.
     `ticketTypes` là tùy chọn, mặc định `ADULT`; phản hồi chứa `holdId`, `expiresAt`,
     `seatNumbers` và báo giá ban đầu.
  2. `POST /api/showtimes/{id}/quote` với
     `{"items":[{"seatNumber":"A1","ticketType":"CHILD"}]}` để lấy giá từng ghế và tổng tiền.
  3. `POST /api/bookings` với `showtimeId`, `holdId`, `items` và `paymentMethod`
     (có thể tiếp tục gửi `seats` như API cũ). `items` phải liệt kê đúng toàn bộ ghế đã giữ.
     Giá được tính lại trên backend khi đặt; cấu hình hoặc hạng thành viên thay đổi sau báo giá
     có thể làm tổng tiền thực tế thay đổi.
  4. `DELETE /api/holds/{holdId}` để hủy giữ chỗ; chỉ chủ hold mới được hủy.
- Ghế đang giữ, kể cả bởi chính người yêu cầu, gây `409` khi tạo hold khác; phản hồi lỗi
  có danh sách tại `data.conflictingSeats`. Hold hết hạn trả `409` khi đặt.
- Công thức: giá suất chiếu × hệ số hạng ghế → giảm theo đối tượng → giảm theo hạng hội viên
  → làm tròn xuống bội số 1.000 đồng **cho từng ghế**, sau đó cộng tổng.
- `HOLD_TTL_MINUTES`, `MAX_TICKETS_PER_BOOKING`, `TICKET_DISCOUNT_*` và `SEAT_MULTIPLIER_*`
  được khởi tạo trong `system_settings` nếu chưa có. Giới hạn ghế giữ dùng trực tiếp
  `MAX_TICKETS_PER_BOOKING`.
- API đặt vé cũ không có `holdId` vẫn sử dụng cách tính giá cũ, nhưng không được đặt ghế
  đang giữ còn hạn. Luồng mới bắt buộc có hold; thông tin loại vé được lưu theo ghế.
- Không hỗ trợ gia hạn hold: gọi giữ lại ghế đang được hold, kể cả hold của chính mình,
  trả `409`. DELETE bởi đúng chủ hold là idempotent với trạng thái `RELEASED`/`EXPIRED`.
- Thay đổi có bổ sung bảng/cột và trạng thái enum trong MySQL. **Sao lưu và thử nâng cấp
  trên cơ sở dữ liệu tách biệt trước khi chạy ứng dụng**, vì Hibernate đang cấu hình cập nhật schema.
  Không dùng dữ liệu thật để kiểm thử thanh toán: các phương thức thanh toán hiện là mô phỏng.

### Backend Testing
```bash
cd backend
./mvnw test
```

### Frontend Testing
```bash
cd frontend
npm run test
```

## 📦 Build & Deploy

### Build Backend
```bash
cd backend
./mvnw clean package
# File JAR: target/movieticket-0.0.1-SNAPSHOT.jar
```

### Build Frontend
```bash
cd frontend
npm run build
# Build output: dist/
```

## 👥 Đóng góp

1. Fork project
2. Tạo branch mới (`git checkout -b feature/AmazingFeature`)
3. Commit changes (`git commit -m 'Add some AmazingFeature'`)
4. Push to branch (`git push origin feature/AmazingFeature`)
5. Tạo Pull Request

## 📝 License

This project is licensed under the MIT License

## 📧 Liên hệ

- **Tên dự án:** Movie Ticket Booking System
- **Trường:** PTIT (Posts and Telecommunications Institute of Technology)
- **Năm:** 2025
- **Môn học:** Lập trình Web (HK4)

---

⭐ **Happy Coding!** ⭐
