# Movie Ticket Booking System

A full-stack **Movie Ticket Booking System** combining an interactive Web Application, a Python + MongoDB backend server, and a Java Swing Desktop application — all synchronized through MongoDB (`MovieTicketDB`).

---

## Features

### Web Application (`index.html` & `ticket.html`)
- **Spotlight Hero & Teaser Integration**: Ambient hero background video (`assets/varanasi-compressed.mp4`) with mute/unmute controls and an embedded YouTube teaser modal.
- **Manual Location & Live GPS Map Picker**: Enter a city/area manually or detect coordinates via device GPS and an interactive **Leaflet + OpenStreetMap** draggable pin (supports Guntur, Hyderabad, Vijayawada, Bengaluru, Mumbai, Chennai, Delhi NCR, and custom locations).
- **Catalog & Showtime Filtering**: Filter by search query, language, format (`IMAX`, `3D`, `Standard`), genre, minimum rating, and upcoming dates/showtimes with automatic rollover when today's shows have ended.
- **Interactive Tiered Seat Matrix**:
  - **Rows H–G**: VIP Recliner (`₹420`)
  - **Rows F–E**: Platinum Executive (`₹280`)
  - **Rows D–C**: Gold Club (`₹200`)
  - **Rows B–A**: Silver Standard (`₹140`)
  - Includes a 5-minute seat reservation hold timer.
- **Simulated 3-Phase Payment Gateway**: Supports Credit/Debit Card, UPI QR, NetBanking, and instant booking confirmation.
- **Mobile-Scannable Digital Boarding Pass & QR Code**: Uses `assets/qrcode.min.js` to generate standard QR codes linking to `ticket.html` with full booking details (Customer Name, Booking Ref, Movie, Theater, Date/Time, Seats, and Total Paid).
- **Booking History & Instant Cancellation**: View booked tickets and cancel reservations with instant seat release.
- **Admin Portal** (default login: `admin@cinema.com` / `admin123`):
  - Add or remove showtimes
  - Add new movies to the catalog
  - View booking metrics, 7-day sales chart, and export analytics as CSV
  - Inspect MongoDB collections in the **Live MongoDB Explorer** tab

### Python + MongoDB Backend (`server.py`)
- Serves static web files on port `8080` (`http://localhost:8080/`)
- Provides REST API endpoints backed by MongoDB (`mongodb://localhost:27017` → `MovieTicketDB`):
  - `GET /api/health` — Checks server and MongoDB connectivity
  - `GET /api/bookings` — Fetches booking records from `ticket booking data`
  - `POST /api/book` — Saves customer ticket bookings into `ticket booking data`, `user_ticket_bookings`, and `bookings`, updates `shows` counters, and appends to `MovieTicket-master/data/seats.txt`

### Java Swing Desktop App (`MovieTicket-master/`)
- Native desktop booking UI (`MovieTicket.java`) connected to MongoDB (`Database.java` via `mongo-java-driver.jar`) with local file fallback (`data/movies.txt`, `data/seats.txt`).
- Supports ticket printing (`PrintTicket.java`), seat autofill (`AutoFillSeats.java`), showtime management (`DateTime.java`), and optional TMDb online movie updates (`GetMoviesOnline.java`).

---

## Project Structure

```text
MovieTicket-master/
├── index.html                      # Main web application UI & booking flow
├── ticket.html                     # Mobile-scannable digital boarding pass view
├── server.py                       # Python HTTP server & MongoDB REST API (port 8080)
├── run.bat                         # Launcher script for the Java desktop app
├── README.md                       # Project documentation
├── .gitignore                      # Git ignore rules
├── assets/                         # Posters, seat icons, QR library, and spotlight video
├── data/
│   └── mongo_data_snapshot.json    # JSON snapshot for the web Admin Explorer
├── scripts/
│   └── populate_user_bookings.js   # mongosh script to seed user ticket booking collections
└── MovieTicket-master/             # Java Swing application source & resources
    ├── MovieTicket.java            # Main Swing GUI
    ├── Database.java               # MongoDB & local file persistence layer
    ├── DateTime.java               # Date & showtime scheduling utilities
    ├── GetMoviesOnline.java        # TMDb API integration
    ├── PrintTicket.java            # Printable ticket receipt support
    ├── AutoFillSeats.java          # Seat population helper
    ├── mongo-java-driver.jar       # MongoDB Java driver
    └── data/                       # Local fallback storage (TRACKME, snapshot)
```

---

## MongoDB Database (`MovieTicketDB`)

The system connects to `mongodb://localhost:27017` (or `MONGODB_URI` for the Java app) using database **`MovieTicketDB`** and maintains the following collections:
- **`movies`**: Movie catalog titles and metadata
- **`shows`**: Showtimes, active/expired status, and seat booking totals
- **`bookings`**: Core seat booking records used by both the Java app and web backend
- **`ticket booking data`** & **`user_ticket_bookings`**: Detailed customer ticket records (`bookingId`, `userName`, `userEmail`, `userPhone`, `city`, `theater`, `screen`, `movie`, `language`, `format`, `showDate`, `showTime`, `seats`, `totalAmount`, `paymentStatus`, `bookingStatus`, `bookedAt`, `ticketQrCode`)

---

## Prerequisites

- **MongoDB** running locally on `mongodb://localhost:27017`
- **Python 3.x** with `pymongo`:
  ```bash
  pip install pymongo
  ```
- **Java JDK 8 or above** (for running the desktop Swing application)

---

## Getting Started

### 1. (Optional) Seed Detailed User Booking Collections
Run the helper script with `mongosh`:
```bash
mongosh MovieTicketDB scripts/populate_user_bookings.js
```

### 2. Start the Web App & MongoDB Backend
From the repository root:
```bash
python server.py
```
Then open **[http://localhost:8080](http://localhost:8080)** in your browser.

### 3. Run the Java Desktop App
Double-click `run.bat`, or run from the `MovieTicket-master/` subfolder:
```bash
cd MovieTicket-master
javac -cp ".;mongo-java-driver.jar" *.java
java -cp ".;mongo-java-driver.jar" MovieTicket local
```
*(Omit `local` if you have a TMDb `APIKEY` file and want to fetch movies online.)*
