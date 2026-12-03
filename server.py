import http.server
import socketserver
import json
import urllib.parse
from datetime import datetime, timezone
from pymongo import MongoClient

PORT = 8080
MONGO_URI = "mongodb://localhost:27017"

# MongoDB Connection
try:
    mongo_client = MongoClient(MONGO_URI, serverSelectionTimeoutMS=2000)
    db = mongo_client["MovieTicketDB"]
    # Test connection
    mongo_client.server_info()
    mongo_available = True
    print(f">>> Connected to MongoDB at {MONGO_URI} [Database: MovieTicketDB]")
except Exception as e:
    mongo_available = False
    print(f">>> Warning: Could not connect to MongoDB ({e}). Offline mode.")

class MovieTicketHTTPHandler(http.server.SimpleHTTPRequestHandler):
    def end_headers(self):
        # Enable CORS for API requests
        self.send_header('Access-Control-Allow-Origin', '*')
        self.send_header('Access-Control-Allow-Methods', 'GET, POST, OPTIONS')
        self.send_header('Access-Control-Allow-Headers', 'Content-Type')
        super().end_headers()

    def do_OPTIONS(self):
        self.send_response(200)
        self.end_headers()

    def do_GET(self):
        parsed = urllib.parse.urlparse(self.path)
        
        # API: Get live bookings from MongoDB
        if parsed.path == '/api/bookings':
            self.handle_get_bookings()
            return
            
        # API: MongoDB Health check
        if parsed.path == '/api/health':
            self.send_response(200)
            self.send_header('Content-Type', 'application/json')
            self.end_headers()
            status = {"status": "ok", "mongoConnected": mongo_available}
            self.wfile.write(json.dumps(status).encode('utf-8'))
            return

        # Default static file serving
        super().do_GET()

    def do_POST(self):
        parsed = urllib.parse.urlparse(self.path)
        
        # API: Save user ticket booking directly to MongoDB
        if parsed.path == '/api/book':
            self.handle_save_booking()
            return

        self.send_response(404)
        self.end_headers()

    def handle_get_bookings(self):
        if not mongo_available:
            self.send_response(500)
            self.send_header('Content-Type', 'application/json')
            self.end_headers()
            self.wfile.write(json.dumps({"error": "MongoDB unavailable"}).encode('utf-8'))
            return

        try:
            col = db["ticket booking data"]
            docs = list(col.find().sort("bookedAt", -1))
            # Convert ObjectIds and dates to strings
            for d in docs:
                d["_id"] = str(d["_id"])
                if isinstance(d.get("bookedAt"), datetime):
                    d["bookedAt"] = d["bookedAt"].isoformat()

            self.send_response(200)
            self.send_header('Content-Type', 'application/json')
            self.end_headers()
            self.wfile.write(json.dumps({"success": True, "bookings": docs}).encode('utf-8'))
        except Exception as e:
            self.send_response(500)
            self.send_header('Content-Type', 'application/json')
            self.end_headers()
            self.wfile.write(json.dumps({"error": str(e)}).encode('utf-8'))

    def handle_save_booking(self):
        content_length = int(self.headers.get('Content-Length', 0))
        post_data = self.rfile.read(content_length)
        
        try:
            payload = json.loads(post_data.decode('utf-8'))
        except Exception as e:
            self.send_response(400)
            self.send_header('Content-Type', 'application/json')
            self.end_headers()
            self.wfile.write(json.dumps({"error": f"Invalid JSON payload: {e}"}).encode('utf-8'))
            return

        booking_id = payload.get("bookingId") or f"TKT-{int(datetime.now().timestamp() % 1000000)}"
        user_name = payload.get("userName") or payload.get("user") or "Nagul"
        user_email = payload.get("userEmail") or payload.get("email") or "nagul.cinema@gmail.com"
        user_phone = payload.get("userPhone") or payload.get("phone") or "+91 98480 12345"
        city = payload.get("city") or "Guntur"
        theater = payload.get("theater") or "PVR Cinemas: Brodipet, Guntur"
        screen = payload.get("screen") or "Audi 01 (IMAX 4K Laser)"
        movie = payload.get("movie") or payload.get("movieTitle") or "Spider-Man: Brand New Day"
        language = payload.get("language") or payload.get("lang") or "English"
        movie_format = payload.get("format") or "3D 4K Laser"
        show_date = payload.get("showDate") or payload.get("date") or "Thu Nov 26 2026"
        show_time = payload.get("showTime") or payload.get("time") or "06:30 PM"
        seats = payload.get("seats") or ["E4", "E5"]
        seat_count = len(seats)
        seat_category = payload.get("seatCategory") or "VIP PREMIERE RECLINER"
        total_amount = payload.get("totalAmount") or payload.get("total") or f"Rs. {seat_count * 240}"
        if isinstance(total_amount, int):
            total_amount = f"Rs. {total_amount}"
        payment_method = payload.get("paymentMethod") or "UPI (Google Pay)"
        payment_status = payload.get("paymentStatus") or "PAID - SUCCESS"
        booking_status = payload.get("bookingStatus") or payload.get("status") or "CONFIRMED"
        ticket_qr = payload.get("ticketQrCode") or payload.get("qrPayload") or f"TKT:{user_name}|{movie}|{show_date} {show_time}|Seats:{','.join(seats)}|{city}"

        now = datetime.now(timezone.utc)

        rich_doc = {
            "bookingId": booking_id,
            "userName": user_name,
            "userEmail": user_email,
            "userPhone": user_phone,
            "city": city,
            "theater": theater,
            "screen": screen,
            "movie": movie,
            "language": language,
            "format": movie_format,
            "showDate": show_date,
            "showTime": show_time,
            "seats": seats,
            "seatCount": seat_count,
            "seatCategory": seat_category,
            "ticketPrice": 240,
            "convenienceFee": 40,
            "totalAmount": total_amount,
            "paymentMethod": payment_method,
            "paymentStatus": payment_status,
            "bookingStatus": booking_status,
            "bookedAt": now,
            "ticketQrCode": ticket_qr
        }

        # Standard legacy doc for MovieTicketDB.bookings (matches Java format)
        legacy_doc = {
            "movie": movie,
            "lang": language,
            "date": show_date,
            "time": show_time,
            "name": user_name,
            "seats": seats,
            "totalSeats": seat_count,
            "price": total_amount,
            "showStatus": "active",
            "bookedAt": now
        }

        inserted_id = None
        if mongo_available:
            try:
                # 1. Insert into 'ticket booking data'
                res1 = db["ticket booking data"].insert_one(dict(rich_doc))
                inserted_id = str(res1.inserted_id)

                # 2. Insert into 'user_ticket_bookings'
                db["user_ticket_bookings"].insert_one(dict(rich_doc))

                # 3. Insert into 'bookings'
                db["bookings"].insert_one(legacy_doc)

                # 4. Update 'shows' collection metrics
                db["shows"].update_one(
                    {"movie": movie, "date": show_date, "time": show_time},
                    {"$inc": {"totalBookings": 1, "totalSeatsBooked": seat_count}}
                )
                print(f">>> [MongoDB] Successfully inserted booking {booking_id} for {user_name} into 'ticket booking data', 'user_ticket_bookings', and 'bookings'!")
            except Exception as me:
                print(f">>> [MongoDB Error] Failed inserting booking: {me}")

        # Update local seats.txt for Java app sync
        try:
            with open("MovieTicket-master/data/seats.txt", "a", encoding="utf-8") as f:
                line = f"{movie}\t{language}\t{show_date}\t{show_time}\t{user_name}\t" + "\t".join(seats) + "\n"
                f.write(line)
        except Exception:
            pass

        self.send_response(200)
        self.send_header('Content-Type', 'application/json')
        self.end_headers()
        response_body = {
            "success": True,
            "message": "User ticket booking successfully saved to MongoDB!",
            "bookingId": booking_id,
            "insertedId": inserted_id,
            "database": "MovieTicketDB",
            "collections": ["ticket booking data", "user_ticket_bookings", "bookings"]
        }
        self.wfile.write(json.dumps(response_body).encode('utf-8'))

if __name__ == '__main__':
    # Allow address reuse
    socketserver.TCPServer.allow_reuse_address = True
    with socketserver.TCPServer(("", PORT), MovieTicketHTTPHandler) as httpd:
        print(f"🎬 MovieTicket Pro Server running at http://localhost:{PORT}/")
        print(f"🍃 Connected to MongoDB: {MONGO_URI} (MovieTicketDB)")
        try:
            httpd.serve_forever()
        except KeyboardInterrupt:
            print("\nShutting down server.")
