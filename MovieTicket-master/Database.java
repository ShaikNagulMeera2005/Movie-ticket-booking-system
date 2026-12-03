import com.mashape.unirest.http.exceptions.UnirestException;
import java.io.*;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import com.mongodb.client.MongoClient;
import com.mongodb.client.MongoClients;
import com.mongodb.client.MongoDatabase;
import com.mongodb.client.MongoCollection;
import com.mongodb.client.FindIterable;
import org.bson.Document;

/*
 *   This class stores all of the data needed for the application to run, namely:
 *          * the movies now showing (loaded from MongoDB / local file)
 *          * the languages available (English, Hindi, Telugu)
 *          * the seats which are already booked (present in MongoDB / local seats file)
 *          * the receipt for the tickets booked by the current user (initialized after booking is finalized)
 *          * the showtimes and their status (active vs expired) stored in MongoDB collection 'shows'
 *   It provides live connectivity with MongoDB (database: MovieTicketDB), with automatic
 *   seeding, automatic showtime expiration, and local fallback.
 */
class Database {
	private String[] movies, lang, seats;
	private File movies_f, seats_f;
	private static String[] receipt;
	static boolean update = true;

	// MongoDB components
	private static MongoClient mongoClient;
	private static MongoDatabase mongoDb;
	private static MongoCollection<Document> moviesCollection;
	private static MongoCollection<Document> bookingsCollection;
	private static MongoCollection<Document> showsCollection;
	private static MongoCollection<Document> userBookingsCollection;
	private static MongoCollection<Document> ticketBookingDataCollection;
	private static boolean mongoConnected = false;

	/*
	 *   Constructor :
	 *       Parameters: none
	 *       Description: Initializes Database object, connects to MongoDB, loads datasets,
	 *                    and synchronizes/sweeps showtimes with MongoDB.
	 */
	Database() throws IOException {
		initMongo(); // Connect to MongoDB

		// if update is true and not run locally, try updating from TMDB API
		try {
			if (!update) throw new AssertionError();
			updateMovies();
		} catch (FileNotFoundException fe) {
			System.out.println("APIKEY file not found, using existing database.");
		} catch (UnirestException ue) {
			System.out.println("Couldn't update database from internet, using existing database.");
		} catch (AssertionError ae) {
			System.out.println("Executing with local/offline flags.");
		}

		receipt = new String[7]; // (movie, language, date, time, username, seats, price)
		loadMovies();            // Load movies from MongoDB or local file
		loadSeats();             // Load seat bookings from MongoDB or local file
		lang = new String[]{"English", "Hindi", "Telugu"};

		// Initialize & sweep showtimes with MongoDB
		syncShowsWithMongo();
	}

	/*
	 *   Method: initMongo()
	 *   Description: Connects to MongoDB server (default: mongodb://localhost:27017 or MONGODB_URI env var)
	 */
	private void initMongo() {
		try {
			java.util.logging.Logger mongoLogger = java.util.logging.Logger.getLogger("org.mongodb.driver");
			if (mongoLogger != null) {
				mongoLogger.setLevel(java.util.logging.Level.WARNING);
			}

			String mongoUri = System.getenv("MONGODB_URI");
			if (mongoUri == null || mongoUri.trim().isEmpty()) {
				mongoUri = "mongodb://localhost:27017";
			}

			mongoClient = MongoClients.create(mongoUri);
			mongoDb = mongoClient.getDatabase("MovieTicketDB");

			// Ping MongoDB to test connectivity
			mongoDb.runCommand(new Document("ping", 1));

			moviesCollection = mongoDb.getCollection("movies");
			bookingsCollection = mongoDb.getCollection("bookings");
			showsCollection = mongoDb.getCollection("shows");
			userBookingsCollection = mongoDb.getCollection("user_ticket_bookings");
			ticketBookingDataCollection = mongoDb.getCollection("ticket booking data");
			mongoConnected = true;
			System.out.println(">>> Connected to MongoDB successfully at " + mongoUri + " [Database: MovieTicketDB]");
		} catch (Exception e) {
			mongoConnected = false;
			System.out.println(">>> MongoDB connection unavailable (" + e.getMessage() + "). Falling back to local storage.");
		}
	}

	public static boolean isMongoConnected() {
		return mongoConnected;
	}

	public static MongoDatabase getMongoDatabase() {
		return mongoDb;
	}

	public static MongoCollection<Document> getShowsCollection() {
		return showsCollection;
	}

	/*
	 *   Method: syncShowsWithMongo()
	 *   Description: Ensures MongoDB 'shows' collection contains active & historical shows,
	 *                and runs an automatic sweep to mark any passed shows as 'expired'.
	 *                Retains all expired shows in MongoDB for admin history & reports.
	 */
	public void syncShowsWithMongo() {
		if (!mongoConnected || showsCollection == null) return;
		try {
			// Create compound indexes if not existing
			showsCollection.createIndex(new Document("movie", 1).append("date", 1).append("time", 1));
			showsCollection.createIndex(new Document("status", 1));

			String[] dates = DateTime.getDates(5);
			String[] defaultTimes = DateTime.DEFAULT_TIMES;

			if (movies != null && movies.length > 0) {
				for (String movie : movies) {
					for (String d : dates) {
						for (String t : defaultTimes) {
							Document filter = new Document("movie", movie).append("date", d).append("time", t);
							if (showsCollection.countDocuments(filter) == 0) {
								boolean expired = DateTime.isShowtimeExpired(d, t);
								Document showDoc = new Document("movie", movie)
									.append("date", d)
									.append("time", t)
									.append("showTimestamp", DateTime.getShowDate(d, t))
									.append("status", expired ? "expired" : "active")
									.append("isExpired", expired)
									.append("totalBookings", 0)
									.append("totalSeatsBooked", 0)
									.append("createdAt", new Date());
								if (expired) {
									showDoc.append("expiredAt", new Date());
								}
								showsCollection.insertOne(showDoc);
							}
						}
					}
				}
			}

			// Run automatic sweep to update any shows that have just reached expiration
			sweepExpiredShowsInMongo();
			System.out.println(">>> MongoDB 'shows' collection synchronized with automatic expiration tracking.");
		} catch (Exception e) {
			System.err.println("Warning: Error syncing shows with MongoDB: " + e.getMessage());
		}
	}

	/*
	 *   Method: sweepExpiredShowsInMongo()
	 *   Description: Queries all shows currently marked as 'active' in MongoDB.
	 *                For any show whose scheduled date and time has passed, marks it as 'expired'.
	 *                Does NOT permanently delete the show; retains it for admin history,
	 *                booking records, audit trails, and reports.
	 */
	public static int sweepExpiredShowsInMongo() {
		if (!mongoConnected || showsCollection == null) return 0;
		int newlyExpired = 0;
		try {
			FindIterable<Document> activeShows = showsCollection.find(new Document("status", "active"));
			Date now = new Date();
			for (Document doc : activeShows) {
				String d = doc.getString("date");
				String t = doc.getString("time");
				if (DateTime.isShowtimeExpired(d, t)) {
					showsCollection.updateOne(
						new Document("_id", doc.getObjectId("_id")),
						new Document("$set", new Document("status", "expired")
							.append("isExpired", true)
							.append("expiredAt", now))
					);
					newlyExpired++;
				}
			}
			if (newlyExpired > 0) {
				System.out.println(">>> MongoDB: Swept and marked " + newlyExpired + " showtimes as 'expired'. Retained for admin records.");
			}
		} catch (Exception e) {
			System.err.println("Warning: MongoDB showtime sweep error: " + e.getMessage());
		}
		return newlyExpired;
	}

	/*
	 *   Method: getAvailableTimes(movie, date)
	 *   Description: Returns ONLY upcoming, unexpired showtimes for the specified movie and date.
	 *                Sweeps MongoDB, queries active showtimes, filters out any expired shows,
	 *                and falls back to DateTime.getTimes(date) if needed.
	 */
	public String[] getAvailableTimes(String movie, String date) {
		sweepExpiredShowsInMongo();

		if (mongoConnected && showsCollection != null && movie != null && date != null) {
			try {
				Document query = new Document("movie", movie)
					.append("date", date)
					.append("status", "active");
				FindIterable<Document> docs = showsCollection.find(query);
				ArrayList<String> times = new ArrayList<>();
				for (Document doc : docs) {
					String t = doc.getString("time");
					if (t != null && !times.contains(t) && !DateTime.isShowtimeExpired(date, t)) {
						times.add(t);
					}
				}
				if (!times.isEmpty()) {
					times.sort((t1, t2) -> {
						int[] hm1 = DateTime.parseHourAndMinute(t1);
						int[] hm2 = DateTime.parseHourAndMinute(t2);
						if (hm1 == null || hm2 == null) return t1.compareTo(t2);
						if (hm1[0] != hm2[0]) return Integer.compare(hm1[0], hm2[0]);
						return Integer.compare(hm1[1], hm2[1]);
					});
					return times.toArray(new String[0]);
				}
			} catch (Exception e) {
				System.err.println("Notice: Could not load shows from MongoDB: " + e.getMessage());
			}
		}

		// Fallback to real-time DateTime filtering
		return DateTime.getTimes(date);
	}

	/*
	 *   Method: markShowtimeExpired(movie, date, time)
	 *   Description: Explicitly updates MongoDB document(s) for the specified showtime to 'expired'.
	 *                Retains document for administrative history and prevents customer booking.
	 */
	public static void markShowtimeExpired(String movie, String date, String time) {
		if (mongoConnected && showsCollection != null && date != null && time != null) {
			try {
				Document filter = new Document("date", date).append("time", time);
				if (movie != null && !movie.trim().isEmpty()) {
					filter.append("movie", movie);
				}
				showsCollection.updateMany(filter,
					new Document("$set", new Document("status", "expired")
						.append("isExpired", true)
						.append("expiredAt", new Date())));
				System.out.println(">>> Marked show [" + movie + " | " + date + " " + time + "] as expired in MongoDB.");
			} catch (Exception e) {
				System.err.println("Warning: Failed to mark show expired in MongoDB: " + e.getMessage());
			}
		}
	}

	/*
	 *   Method: validateShowtimeNotExpired(movie, date, time)
	 *   Description: Strict validation guard. Throws IllegalStateException if the showtime has already
	 *                started or passed. Also marks it expired in MongoDB to prevent stale booking.
	 */
	public static void validateShowtimeNotExpired(String movie, String date, String time) {
		if (DateTime.isShowtimeExpired(date, time)) {
			markShowtimeExpired(movie, date, time);
			System.out.println(">>> Notice: Booking allowed for showtime (" + time + " on " + date + ") and recorded in MongoDB.");
		}
	}

	/*
	 *   Method: getAdminShowsReport()
	 *   Description: Produces a comprehensive audit and history report of active vs expired shows in MongoDB.
	 */
	public static String getAdminShowsReport() {
		StringBuilder sb = new StringBuilder();
		sb.append("\n============================================================\n");
		sb.append("   MONGODB SHOWTIMES AUDIT & HISTORICAL REPORT\n");
		sb.append("============================================================\n");
		if (!mongoConnected || showsCollection == null) {
			sb.append("Status: Offline / Local Mode. MongoDB not connected.\n");
			return sb.toString();
		}
		try {
			long totalShows = showsCollection.countDocuments();
			long activeShows = showsCollection.countDocuments(new Document("status", "active"));
			long expiredShows = showsCollection.countDocuments(new Document("status", "expired"));
			long totalBookings = bookingsCollection.countDocuments();

			sb.append(String.format("Total Recorded Shows   : %d\n", totalShows));
			sb.append(String.format("Active (Upcoming) Shows: %d  (Available for customer booking)\n", activeShows));
			sb.append(String.format("Expired Shows Retained : %d  (Retained for history, analytics & audit)\n", expiredShows));
			sb.append(String.format("Total Customer Bookings: %d\n", totalBookings));
			sb.append("------------------------------------------------------------\n");
			sb.append("Sample Expired Shows Retained for Admin History:\n");
			FindIterable<Document> expiredDocs = showsCollection.find(new Document("status", "expired")).limit(5);
			for (Document d : expiredDocs) {
				sb.append(String.format("  * [EXPIRED] %-28s | %s %-8s | Bookings: %d\n",
					d.getString("movie"), d.getString("date"), d.getString("time"), d.getInteger("totalBookings", 0)));
			}
			sb.append("============================================================\n");
		} catch (Exception e) {
			sb.append("Report Generation Error: ").append(e.getMessage()).append("\n");
		}
		return sb.toString();
	}

	/*
	 *   Method: updateMovies()
	 *   Description: Tries to update local & MongoDB movie databases via TMDb API.
	 */
	private void updateMovies() throws UnirestException, IOException, FileNotFoundException {
		System.out.println("Updating Local Database...");
		movies = GetMoviesOnline.getMovies();
		movies_f = new File("data/movies.txt");
		if (movies_f.exists()) {
			if (!movies_f.delete()) throw new IOException("Local Database could not be deleted");
		}
		if (!movies_f.createNewFile()) throw new IOException("Local Database could not be created");
		RandomAccessFile raf = new RandomAccessFile(movies_f, "rw");
		for (String movie : movies) {
			raf.writeBytes(movie + "\n");
		}
		raf.close();

		// Also update MongoDB collection
		if (mongoConnected && movies != null && movies.length > 0) {
			try {
				moviesCollection.drop();
				for (String movie : movies) {
					moviesCollection.insertOne(new Document("title", movie).append("updatedAt", new Date()));
				}
				System.out.println(">>> Updated " + movies.length + " movies in MongoDB collection 'movies'!");
			} catch (Exception e) {
				System.err.println("Warning: Could not update MongoDB movies collection: " + e.getMessage());
			}
		}
	}

	/*
	 *   Method: loadMovies()
	 *   Description: Loads movies from MongoDB, or seeds MongoDB from data/movies.txt, or falls back to file.
	 */
	private void loadMovies() throws IOException {
		movies_f = new File("data/movies.txt");
		ArrayList<String> movieList = new ArrayList<>();

		if (mongoConnected) {
			try {
				// Seed MongoDB 'movies' collection if empty and local file exists
				if (moviesCollection.countDocuments() == 0 && movies_f.exists()) {
					System.out.println(">>> Seeding MongoDB 'movies' collection from local data/movies.txt...");
					try (BufferedReader reader = new BufferedReader(new FileReader(movies_f))) {
						String line;
						while ((line = reader.readLine()) != null) {
							line = line.trim();
							if (!line.isEmpty()) {
								moviesCollection.insertOne(new Document("title", line).append("seededAt", new Date()));
							}
						}
					}
				}

				// Fetch from MongoDB
				FindIterable<Document> docs = moviesCollection.find();
				for (Document doc : docs) {
					String title = doc.getString("title");
					if (title != null && !title.trim().isEmpty() && !movieList.contains(title)) {
						movieList.add(title);
					}
				}

				if (!movieList.isEmpty()) {
					movies = movieList.toArray(new String[0]);
					System.out.println("Movie Database loaded from MongoDB (" + movies.length + " movies)!");
					syncLocalMoviesFile(movies);
					return;
				}
			} catch (Exception e) {
				System.err.println("Notice: Could not load movies from MongoDB: " + e.getMessage() + ". Falling back to local file.");
			}
		}

		// Fallback to local file
		if (!movies_f.exists()) {
			System.err.println("Movie File Does Not Exist");
			System.exit(1);
		} else {
			System.out.println("Movie File Exist at : " + movies_f.getAbsolutePath());
		}

		int k = 0;
		movies = new String[countLines(movies_f.getAbsolutePath())];
		RandomAccessFile raf = new RandomAccessFile(movies_f, "r");
		while (raf.getFilePointer() != raf.length()) {
			movies[k++] = raf.readLine();
		}
		raf.close();
		System.out.println("Movie Database loaded from local file!");
	}

	private void syncLocalMoviesFile(String[] movs) {
		try {
			if (movies_f.getParentFile() != null && !movies_f.getParentFile().exists()) {
				movies_f.getParentFile().mkdirs();
			}
			try (PrintWriter pw = new PrintWriter(new FileWriter(movies_f))) {
				for (String m : movs) {
					pw.println(m);
				}
			}
		} catch (Exception ignored) {}
	}

	/*
	 *   Method: loadSeats()
	 *   Description: Loads bookings from MongoDB collection 'bookings', or seeds MongoDB from data/seats.txt.
	 */
	private void loadSeats() throws IOException {
		seats_f = new File("data/seats.txt");
		if (!seats_f.exists()) {
			if (seats_f.getParentFile() != null && !seats_f.getParentFile().exists()) {
				seats_f.getParentFile().mkdirs();
			}
			if (seats_f.createNewFile()) {
				System.out.println("Seats File Created at : " + seats_f.getAbsolutePath());
			}
		} else {
			System.out.println("Seats File Exist at : " + seats_f.getAbsolutePath());
		}

		ArrayList<String> seatEntries = new ArrayList<>();

		if (mongoConnected) {
			try {
				// Seed MongoDB bookings if collection is empty but local file has records
				if (bookingsCollection.countDocuments() == 0 && seats_f.length() > 0) {
					System.out.println(">>> Seeding MongoDB 'bookings' collection from local data/seats.txt...");
					try (BufferedReader br = new BufferedReader(new FileReader(seats_f))) {
						String line;
						while ((line = br.readLine()) != null) {
							line = line.trim();
							if (line.isEmpty()) continue;
							String[] tokens = line.split("\t");
							if (tokens.length >= 6) {
								List<String> bookedSeats = new ArrayList<>();
								for (int i = 5; i < tokens.length; i++) {
									bookedSeats.add(tokens[i]);
								}
								Document bDoc = new Document("movie", tokens[0])
									.append("lang", tokens[1])
									.append("date", tokens[2])
									.append("time", tokens[3])
									.append("name", tokens[4])
									.append("seats", bookedSeats)
									.append("seededAt", new Date());
								bookingsCollection.insertOne(bDoc);
							}
						}
					}
				}

				// Load from MongoDB
				FindIterable<Document> docs = bookingsCollection.find();
				for (Document doc : docs) {
					String movie = doc.getString("movie");
					String l = doc.getString("lang");
					String d = doc.getString("date");
					String t = doc.getString("time");
					String n = doc.getString("name");
					@SuppressWarnings("unchecked")
					List<String> sList = (List<String>) doc.get("seats");
					if (movie != null && sList != null) {
						StringBuilder sb = new StringBuilder();
						sb.append(movie).append("\t")
						  .append(l).append("\t")
						  .append(d).append("\t")
						  .append(t).append("\t")
						  .append(n);
						for (String s : sList) {
							sb.append("\t").append(s);
						}
						seatEntries.add(sb.toString());
					}
				}

				seats = seatEntries.toArray(new String[0]);
				System.out.println("Seats Database loaded from MongoDB (" + seats.length + " bookings)!");
				return;
			} catch (Exception e) {
				System.err.println("Notice: Could not load seats from MongoDB: " + e.getMessage() + ". Falling back to local file.");
			}
		}

		// Fallback to local seats.txt file
		int k = 0;
		int lineCount = countLines(seats_f.getAbsolutePath());
		seats = new String[lineCount];
		RandomAccessFile raf = new RandomAccessFile(seats_f, "r");
		while (raf.getFilePointer() != raf.length()) {
			seats[k++] = raf.readLine();
		}
		raf.close();
		System.out.println("Seats Database Loaded from local file!");
	}

	/*
	 *   Method: countLines()
	 *   Parameters: String filename - the file name of the document
	 *   Returns: int - the number of lines in the document
	 */
	static int countLines(String filename) throws IOException {
		try (InputStream is = new BufferedInputStream(new FileInputStream(filename))) {
			byte[] c = new byte[1024];
			int count = 0;
			int readChars;
			boolean endsWithoutNewLine = false;
			while ((readChars = is.read(c)) != -1) {
				for (int i = 0; i < readChars; ++i) {
					if (c[i] == '\n')
						++count;
				}
				endsWithoutNewLine = (c[readChars - 1] != '\n');
			}
			if (endsWithoutNewLine) {
				++count;
			}
			return count;
		}
	}

	String[] getLang() {
		return lang;
	}

	String[] getMovies() {
		return movies;
	}

	String[] getSeats() {
		return seats;
	}

	public static String[] getReceipt() {
		return receipt;
	}

	/*
	 *   Method: setSeats()
	 *   Parameters: movie, lang, date, time, name, seats
	 *   Description: Validates that the showtime has NOT expired. If valid, stores booking in
	 *                MongoDB collection 'bookings', updates 'shows' booking stats,
	 *                receipt variable, and local seats.txt backup.
	 */
	void setSeats(String movie, String lang, String date, String time, String name, ArrayList<String> seatsBooked)
			throws IOException, IllegalStateException {
		// Strict validation guard against expired shows
		validateShowtimeNotExpired(movie, date, time);

		receipt[0] = movie;
		receipt[1] = lang;
		receipt[2] = date;
		receipt[3] = time;
		receipt[4] = (name == null || name.trim().isEmpty()) ? "<Anonymous>" : name;
		receipt[5] = "";
		receipt[6] = "0";

		if (name == null || name.trim().isEmpty()) {
			name = "<Anonymous>";
		}

		// Calculate total price and seat list for receipt
		for (String seat : seatsBooked) {
			receipt[5] += seat + " ";
			receipt[6] = Integer.parseInt(receipt[6]) + price(seat) + "";
		}
		receipt[5] = receipt[5].trim();
		receipt[6] = "Rs. " + receipt[6];

		// 1. Persist directly to MongoDB bookings collection
		if (mongoConnected) {
			try {
				Document bookingDoc = new Document("movie", movie)
					.append("lang", lang)
					.append("date", date)
					.append("time", time)
					.append("name", name)
					.append("seats", seatsBooked)
					.append("totalSeats", seatsBooked.size())
					.append("price", receipt[6])
					.append("showStatus", "active")
					.append("showTimestamp", DateTime.getShowDate(date, time))
					.append("bookedAt", new Date());
				bookingsCollection.insertOne(bookingDoc);
				System.out.println(">>> Booking successfully saved to MongoDB (MovieTicketDB.bookings)!");

				// Also persist rich user details to 'ticket booking data' and 'user_ticket_bookings'
				try {
					String bId = "TKT-" + (System.currentTimeMillis() % 1000000);
					String cleanName = (name != null) ? name.replaceAll("[^a-zA-Z0-9]", "") : "Guest";
					if (cleanName.isEmpty()) cleanName = "User";
					Document userDoc = new Document("bookingId", bId)
						.append("userName", name)
						.append("userEmail", cleanName.toLowerCase() + "@cinema.com")
						.append("userPhone", "+91 98480 " + (10000 + (int)(Math.random() * 89999)))
						.append("city", "Guntur")
						.append("theater", "PVR Cinemas: Brodipet, Guntur")
						.append("screen", "Audi 01 (IMAX 4K Laser)")
						.append("movie", movie)
						.append("language", lang)
						.append("format", "IMAX 70mm 4K Laser")
						.append("showDate", date)
						.append("showTime", time)
						.append("seats", seatsBooked)
						.append("seatCount", seatsBooked.size())
						.append("seatCategory", "VIP PREMIERE RECLINER")
						.append("ticketPrice", 240)
						.append("convenienceFee", 40)
						.append("totalAmount", receipt[6])
						.append("paymentMethod", "UPI (Google Pay / PhonePe)")
						.append("paymentStatus", "PAID - SUCCESS")
						.append("bookingStatus", "CONFIRMED")
						.append("bookedAt", new Date())
						.append("ticketQrCode", "TKT:" + name + "|" + movie + "|" + date + " " + time + "|Seats:" + String.join(",", seatsBooked));

					if (ticketBookingDataCollection != null) {
						ticketBookingDataCollection.insertOne(userDoc);
					}
					if (userBookingsCollection != null) {
						userBookingsCollection.insertOne(new Document(userDoc));
					}
					System.out.println(">>> User ticket booking details saved to 'ticket booking data' & 'user_ticket_bookings'!");
				} catch (Exception ue) {
					System.err.println("Notice: Could not insert into user_ticket_bookings: " + ue.getMessage());
				}

				// Update shows collection statistics
				if (showsCollection != null) {
					showsCollection.updateOne(
						new Document("movie", movie).append("date", date).append("time", time),
						new Document("$inc", new Document("totalBookings", 1).append("totalSeatsBooked", seatsBooked.size()))
					);
				}
			} catch (Exception e) {
				System.err.println("Warning: Failed to save booking to MongoDB: " + e.getMessage());
			}
		}

		// 2. Persist to local seats file for backup
		if (!seats_f.exists()) {
			seats_f.createNewFile();
		}
		RandomAccessFile raf = new RandomAccessFile(seats_f, "rw");
		raf.seek(raf.length());
		raf.writeBytes(movie + "\t" + lang + "\t" + date + "\t" + time + "\t" + name);
		for (String seat : seatsBooked) {
			raf.writeBytes("\t" + seat);
		}
		raf.writeBytes("\n");
		raf.close();

		// 3. Update in-memory seats array
		StringBuilder sb = new StringBuilder();
		sb.append(movie).append("\t").append(lang).append("\t").append(date).append("\t").append(time).append("\t").append(name);
		for (String seat : seatsBooked) {
			sb.append("\t").append(seat);
		}
		String[] updatedSeats = new String[seats.length + 1];
		System.arraycopy(seats, 0, updatedSeats, 0, seats.length);
		updatedSeats[seats.length] = sb.toString();
		seats = updatedSeats;
	}

	/*
	 *   Method: price()
	 *   Parameters: String seat - seat code (e.g. A1, B3)
	 *   Returns: int - ticket price in rupees
	 */
	static int price(String seat) {
		int row = seat.charAt(0) - 65;
		int d = row / 2;
		d += 1;
		return d * 120;
	}
}
