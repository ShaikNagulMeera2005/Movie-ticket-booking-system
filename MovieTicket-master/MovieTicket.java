import javax.swing.*;
import java.awt.*;
import java.awt.event.*;
import java.io.*;
import java.util.ArrayList;

/*
 * This is the main class of the program, containing methods dedicated to showing particular scenes.
 * It coordinates the UI, MongoDB connectivity, dynamic showtime refresh, and automatic showtime expiration.
 */
public class MovieTicket implements ActionListener {
	static JFrame f;                     // Frame which contains the UI
	private JButton next, back, print;   // Buttons for navigation
	private JComboBox<String> movies, lang, date, time; // Combo Boxes for choosing movie, lang, date and time
	private String name;                // String storing user's name
	private Database db;                // Database which contains all data & MongoDB connectivity
	private JLabel t1, t2, t3;          // Text Fields for various uses
	private JLabel dynamicStatusLabel;  // Status label indicating dynamic showtime refresh status
	static ImageIcon icon;              // Image of application's icon
	private static ImageIcon[] seatIcons; // Images of icon of seats (not clicked, clicked)
	private int width, height, movie_sel, lang_sel, date_sel, time_sel, scene;
	private JButton[][] seats = new JButton[10][6]; // Buttons for choosing seats
	private ArrayList<String> seats_booked; // Array containing all previous seat bookings
	private javax.swing.Timer dynamicRefreshTimer; // Background timer dynamically checking for expired shows

	/*
	 *   Constructor :
	 *       Parameters: none
	 *       Description: Initializes MovieTicket object, connects to database, inputs user's name,
	 *                    starts dynamic showtime expiration background timer, and loads scene 1.
	 */
	private MovieTicket() throws IOException {
		width = 460; height = 280;  // setting the dimensions of the frame of the application
		db = new Database();                // creating new database object
		icon = new ImageIcon("assets/icon.png");    // loading assets
		seatIcons = new ImageIcon[2];
		seats_booked = new ArrayList<>();
		for (int i = 0; i < 2; i++) {
			seatIcons[i] = new ImageIcon("assets/seat" + i + ".png");  // loading assets
		}
		input();                           // Inputting the user's name

		// Start background timer to dynamically refresh showtimes every 15 seconds
		initDynamicRefreshTimer();

		f = new JFrame("MovieTicket");     // Creating the frame
		scene = 1;                         // Setting current scene = 1
		sc1();                             // Starting scene 1.
	}

	/*
	 *   Method: initDynamicRefreshTimer()
	 *   Description: Starts a Swing timer running in the background every 15 seconds while the app is active.
	 *                If the customer is currently on Scene 2 (date/time selection), it automatically
	 *                sweeps MongoDB, removes any showtime that just expired in real time, and alerts the customer.
	 */
	private void initDynamicRefreshTimer() {
		dynamicRefreshTimer = new javax.swing.Timer(15000, new ActionListener() {
			@Override
			public void actionPerformed(ActionEvent e) {
				if (scene == 2) {
					refreshTimeComboBox(false);
				}
			}
		});
		dynamicRefreshTimer.start();
	}

	/*
	 *   Method: main()
	 *   Parameters: String[] args - for passing additional arguments
	 *   Returns: void
	 *   Description: This method runs the program.
	 */
	public static void main(String[] args) throws IOException {
		if (args.length > 0) {           // If an argument is passed
			for (String arg : args) {
				if (arg.equalsIgnoreCase("local")) { // If any argument is 'local'
					Database.update = false; // Run locally
				}
				if (arg.equalsIgnoreCase("report")) { // Print admin showtime audit report
					Database d = new Database();
					System.out.println(Database.getAdminShowsReport());
					System.exit(0);
				}
			}
		}
		new MovieTicket();   // Start program
	}

	/*
	 *   Method: input()
	 *   Parameters: none
	 *   Returns: void
	 *   Description: Inputs the user's name and stores it in global variable
	 */
	private void input() {
		// Input Prompt for inputting username
		name = JOptionPane.showInputDialog(null,
				"Enter name: ",
				"Username Input - MovieTicket",
				JOptionPane.PLAIN_MESSAGE);
		// If user presses cancel or enters empty name, default to Guest
		if (name == null || name.trim().isEmpty()) {
			name = "Guest";
		}
		// Remove any illegal character from username
		for (int i = 0; i < name.length(); i++) {
			if (!Character.isLetter(name.charAt(i))) {
				name = name.substring(0, i) + name.substring(i + 1);
				i--;
			}
		}
		// If name is too long, truncate it
		if (name.length() > 20) {
			name = name.substring(0, 20) + "...";
		}
	}

	/*
	 *   Method: showPromoDialog()
	 *   Description: Displays an exclusive promotion popup for the movie Varanasi.
	 */
	private void showPromoDialog() {
		JDialog promoDialog = new JDialog(f, "Exclusive Movie Promotion - VARANASI", true);
		promoDialog.setLayout(new BorderLayout(15, 10));
		promoDialog.setSize(530, 350);
		promoDialog.setResizable(false);
		promoDialog.setLocationRelativeTo(f);

		// Left: Original Varanasi poster
		File promoFile = new File("assets/varanasi_promo.jpg");
		if (promoFile.exists()) {
			try {
				ImageIcon rawIcon = new ImageIcon(promoFile.getAbsolutePath());
				Image scaledImg = rawIcon.getImage().getScaledInstance(150, 225, Image.SCALE_SMOOTH);
				JLabel posterLabel = new JLabel(new ImageIcon(scaledImg));
				posterLabel.setBorder(BorderFactory.createEmptyBorder(10, 15, 10, 5));
				promoDialog.add(posterLabel, BorderLayout.WEST);
			} catch (Exception ignored) { }
		}

		// Center: Promotion Details
		JLabel promoText = new JLabel(
			"<html><div style='font-family:sans-serif;'>" +
			"<span style='background:#b30000;color:white;padding:3px 6px;font-size:10px;font-weight:bold;'>EXCLUSIVE PROMOTION</span><br>" +
			"<h2 style='margin:6px 0 2px 0;color:#8B0000;font-size:18px;'>S.S. Rajamouli's VARANASI</h2>" +
			"<p style='margin:0;font-size:12px;color:#222;line-height:1.4;'>" +
			"<b>Starring:</b> Superstar Mahesh Babu, Priyanka Chopra, Prithviraj Sukumaran<br>" +
			"<b>Directed by:</b> S.S. Rajamouli<br>" +
			"<b>Music:</b> M.M. Keeravaani | <b>Producer:</b> Sri Durga Arts<br>" +
			"<b>Format:</b> Filmed for IMAX 70mm<br><br>" +
			"⚡ <i>An epic mythological sci-fi adventure through ancient eras!</i><br><br>" +
			"🎟️ <b>Special Perk:</b> Exclusive <b>VARANASI Teaser Screening</b> with your booked tickets!" +
			"</p>" +
			"</div></html>"
		);
		promoText.setBorder(BorderFactory.createEmptyBorder(15, 5, 10, 15));
		promoDialog.add(promoText, BorderLayout.CENTER);

		// Bottom: Continue button
		JPanel bottomPanel = new JPanel();
		JButton continueBtn = new JButton("Continue Booking >");
		continueBtn.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 12));
		continueBtn.setBackground(new Color(180, 0, 0));
		continueBtn.setForeground(Color.WHITE);
		continueBtn.setFocusPainted(false);
		continueBtn.addActionListener(e -> promoDialog.dispose());
		bottomPanel.add(continueBtn);
		bottomPanel.setBorder(BorderFactory.createEmptyBorder(0, 0, 15, 0));
		promoDialog.add(bottomPanel, BorderLayout.SOUTH);

		promoDialog.setVisible(true);
	}

	/*
	 *   Method: sc1()
	 *   Description: Paints scene 1 on frame (choose movie and language).
	 */
	private void sc1() {
		// Configure Frame
		f.setSize(width, height);        // Sets the size of frame
		f.setLocationRelativeTo(null);   // Center the frame on screen
		f.setDefaultCloseOperation(WindowConstants.EXIT_ON_CLOSE);
		f.setIconImage(icon.getImage());
		// Configure next button
		next = new JButton();
		next.setText("Next>");
		next.setBounds(width - 95, 170, 75, 25);
		next.addActionListener(this);
		// Configure movies combo box
		String[] mov = db.getMovies();
		movies = new JComboBox<>(mov);
		movies.setBounds(100, 70, 260, 25);
		movies.setSelectedIndex(-1);
		// Configure language combo box
		lang = new JComboBox<>(db.getLang());
		lang.setBounds(100, 115, 260, 25);
		lang.setSelectedIndex(-1);
		// Configure text fields
		t1 = new JLabel();
		t1.setText("Movie: ");
		t1.setBounds(0, 70, 100, 25);
		t1.setHorizontalAlignment(SwingConstants.CENTER);

		t2 = new JLabel();
		t2.setText("Language: ");
		t2.setBounds(0, 115, 100, 25);
		t2.setHorizontalAlignment(SwingConstants.CENTER);

		t3 = new JLabel();
		t3.setText("Welcome " + name);
		t3.setHorizontalAlignment(SwingConstants.CENTER);
		t3.setBounds(0, 10, width, 20);

		// MongoDB connection status indicator
		JLabel dbStatus = new JLabel(Database.isMongoConnected() ? "● MongoDB Connected (MovieTicketDB)" : "○ Storage: Local Files");
		dbStatus.setForeground(Database.isMongoConnected() ? new Color(0, 150, 70) : Color.GRAY);
		dbStatus.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 10));
		dbStatus.setHorizontalAlignment(SwingConstants.CENTER);
		dbStatus.setBounds(0, 35, width, 18);

		// Promotional Banner
		JLabel promoBanner = new JLabel("🔥 Promo: Watch S.S. Rajamouli's VARANASI Teaser With Every Show!");
		promoBanner.setForeground(new Color(180, 0, 0));
		promoBanner.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 10));
		promoBanner.setHorizontalAlignment(SwingConstants.CENTER);
		promoBanner.setBounds(0, 210, width, 20);

		// Add all elements to the frame
		f.add(movies);
		f.add(next);
		f.add(lang);
		f.add(t1);
		f.add(t2);
		f.add(t3);
		f.add(dbStatus);
		f.add(promoBanner);
		f.setLayout(null);
		f.setVisible(true);
	}

	/*
	 *   Method: sc2()
	 *   Description: Scene 2 lets the user choose Date and Time.
	 *                Only active, upcoming showtimes are displayed. Expired shows are
	 *                automatically removed and not available for customer booking.
	 */
	private void sc2() {
		// Selected movie display
		String movie = movies.getItemAt(movie_sel);
		if (movie.length() > 50) movie = movie.substring(0, 50) + "...";
		t1.setText("Movie:  " + movie);
		t1.setBounds(30, 8, width - 40, 18);
		t1.setHorizontalAlignment(SwingConstants.LEFT);

		// Selected language display
		t2.setText("Language:  " + lang.getSelectedItem());
		t2.setBounds(30, 28, width - 40, 18);
		t2.setHorizontalAlignment(SwingConstants.LEFT);

		// Back and Next buttons
		back = new JButton("<Back");
		back.setBounds(10, 168, 75, 25);
		back.addActionListener(this);

		next.setBounds(width - 95, 168, 75, 25);

		// Date combo box: 5 days starting from today
		String[] availableDates = DateTime.getDates(5);
		date = new JComboBox<>(availableDates);
		date.setBounds(100, 58, 260, 25);
		date.setSelectedIndex(0); // Default to today
		date.addActionListener(this);

		// Time combo box: initialized dynamically with only active, upcoming shows
		time = new JComboBox<>();
		time.setBounds(100, 95, 260, 25);

		// Labels for Date and Time
		t3 = new JLabel("Date: ");
		t3.setHorizontalAlignment(SwingConstants.CENTER);
		t3.setBounds(0, 58, 100, 25);

		JLabel t4 = new JLabel("Time: ");
		t4.setHorizontalAlignment(SwingConstants.CENTER);
		t4.setBounds(0, 95, 100, 25);

		// Dynamic Status Bar: indicates real-time expiration monitoring
		dynamicStatusLabel = new JLabel("● Live Showtime Filter: Expired shows automatically removed");
		dynamicStatusLabel.setForeground(new Color(0, 130, 60));
		dynamicStatusLabel.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 10));
		dynamicStatusLabel.setHorizontalAlignment(SwingConstants.CENTER);
		dynamicStatusLabel.setBounds(0, 132, width, 18);

		// Promo banner at bottom
		JLabel promoBanner2 = new JLabel("🎬 Sponsored Promo: VARANASI (Mahesh Babu) - In Theatres 2027!");
		promoBanner2.setForeground(new Color(180, 0, 0));
		promoBanner2.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 10));
		promoBanner2.setHorizontalAlignment(SwingConstants.CENTER);
		promoBanner2.setBounds(0, 210, width, 20);

		// Add elements
		f.add(t1);
		f.add(t2);
		f.add(t3);
		f.add(t4);
		f.add(date);
		f.add(time);
		f.add(dynamicStatusLabel);
		f.add(next);
		f.add(back);
		f.add(promoBanner2);

		// Populate time combo box with only unexpired shows for current date
		refreshTimeComboBox(true);
	}

	/*
	 *   Method: refreshTimeComboBox(boolean resetSelection)
	 *   Description: Dynamically queries MongoDB and DateTime to populate only active upcoming showtimes.
	 *                Automatically detects any newly expired showtimes and removes them from the dropdown.
	 *                If the user currently has an expired show highlighted, it unselects it and alerts the user.
	 */
	private void refreshTimeComboBox(boolean resetSelection) {
		if (date == null || time == null || movie_sel < 0) return;
		String curDate = (String) date.getSelectedItem();
		if (curDate == null) return;

		String curMovie = movies.getItemAt(movie_sel);
		String[] available = db.getAvailableTimes(curMovie, curDate);

		String prevSelected = (String) time.getSelectedItem();

		// Check if list of showtimes changed
		boolean changed = (time.getItemCount() != available.length);
		if (!changed) {
			for (int i = 0; i < available.length; i++) {
				if (!available[i].equals(time.getItemAt(i))) {
					changed = true;
					break;
				}
			}
		}

		if (changed || resetSelection) {
			time.removeAllItems();
			if (available.length == 0) {
				time.addItem("[No Upcoming Shows Today]");
				time.setEnabled(false);
				if (dynamicStatusLabel != null) {
					dynamicStatusLabel.setText("⚠️ All shows for " + curDate + " have started. Please choose another date.");
					dynamicStatusLabel.setForeground(new Color(180, 50, 0));
				}
			} else {
				time.setEnabled(true);
				for (String t : available) {
					time.addItem(t);
				}
				if (!resetSelection && prevSelected != null) {
					boolean stillValid = false;
					for (String t : available) {
						if (t.equals(prevSelected)) {
							time.setSelectedItem(prevSelected);
							stillValid = true;
							break;
						}
					}
					if (!stillValid) {
						time.setSelectedIndex(-1);
						if (dynamicStatusLabel != null) {
							dynamicStatusLabel.setText("🔔 Showtime " + prevSelected + " has expired and was removed in real time.");
							dynamicStatusLabel.setForeground(new Color(180, 0, 0));
						}
					}
				} else {
					time.setSelectedIndex(-1);
					if (dynamicStatusLabel != null) {
						dynamicStatusLabel.setText("● Showing " + available.length + " upcoming shows for " + curDate);
						dynamicStatusLabel.setForeground(new Color(0, 130, 60));
					}
				}
			}
			f.revalidate();
			f.repaint();
		}
	}

	/*
	 *   Method: sc3()
	 *   Description: Scene 3 lets the user choose seats for the selected upcoming show.
	 */
	private void sc3() {
		t1.setText("---------------- Screen here ----------------");
		t1.setHorizontalAlignment(SwingConstants.CENTER);
		t1.setBounds(width / 2 - 150, 10, 300, 25);

		next.setBounds(width - 95, 10, 75, 25);
		back.setBounds(10, 10, 75, 25);
		String[] seats_oc = db.getSeats();

		int xs = (width - 20) / seats.length;
		int ys = (height - 85) / seats[0].length;
		for (int i = 0; i < seats.length; i++) {
			for (int j = 0; j < seats[i].length; j++) {
				String seatCode = "" + (char)(j + 65) + (i + 1);
				JButton seat = new JButton();
				seat.setBounds(10 + (xs * i), 40 + (ys * j), xs - 2, ys - 2);
				seat.setIcon(seatIcons[0]);
				seat.setText(seatCode);
				seat.setMargin(new Insets(0, 0, 0, 0));
				seat.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 9));
				seat.setForeground(Color.BLACK);
				seat.setHorizontalTextPosition(JButton.CENTER);
				seat.setVerticalTextPosition(JButton.CENTER);
				seat.addActionListener(this);
				seat.setToolTipText("Rs. " + Database.price(seatCode));
				f.add(seat);
				seats[i][j] = seat;
			}
		}

		// Disable seats that are already booked for this specific show
		String selMovie = movies.getItemAt(movie_sel);
		String selLang = (String) lang.getSelectedItem();
		String selDate = (String) date.getSelectedItem();
		String selTime = (String) time.getSelectedItem();

		for (String st : seats_oc) {
			String[] tokens = st.split("\t");
			if (tokens.length < 6) continue;
			if (tokens[0].equals(selMovie))
				if (tokens[1].equals(selLang))
					if (tokens[2].equals(selDate))
						if (tokens[3].equals(selTime)) {
							for (int j = 5; j < tokens.length; j++) {
								String seatID = tokens[j];
								int y = seatID.charAt(0) - 65;
								int x = Integer.parseInt(seatID.substring(1)) - 1;
								if (x >= 0 && x < seats.length && y >= 0 && y < seats[0].length) {
									seats[x][y].setEnabled(false);
									seats[x][y].removeActionListener(this);
								}
							}
						}
		}

		// Promo banner in scene 3
		JLabel promoBanner3 = new JLabel("📢 Sponsored Promo: S.S. Rajamouli's VARANASI (Mahesh Babu)");
		promoBanner3.setForeground(new Color(150, 20, 20));
		promoBanner3.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 9));
		promoBanner3.setHorizontalAlignment(SwingConstants.CENTER);
		promoBanner3.setBounds(0, height - 35, width, 18);

		f.add(t1); f.add(next); f.add(back); f.add(promoBanner3);
		seats_booked = new ArrayList<>();
	}

	/*
	 *   Method: sc4()
	 *   Description: Scene 4 confirms that tickets have been booked and saves record to MongoDB.
	 */
	private void sc4() throws IOException {
		t1.setText("Tickets Booked Successfully!");
		t1.setHorizontalAlignment(SwingConstants.CENTER);
		t1.setBounds(width / 2 - 125, 10, 250, 20);

		t2.setText("Your tickets have been booked successfully.");
		t2.setHorizontalAlignment(SwingConstants.CENTER);
		t2.setBounds(width / 2 - 200, 45, 400, 20);

		t3.setText("You can now exit the window or print your tickets.");
		t3.setHorizontalAlignment(SwingConstants.CENTER);
		t3.setBounds(width / 2 - 200, 75, 400, 20);

		JLabel promoCard = new JLabel("<html><div style='text-align:center;color:#8B0000;font-size:11px;'>" +
				"<b>🎁 Promotional Bonus:</b> Free Teaser Pass for <b>S.S. Rajamouli's VARANASI</b> included!" +
				"</div></html>");
		promoCard.setHorizontalAlignment(SwingConstants.CENTER);
		promoCard.setBounds(20, 110, width - 40, 35);

		next.setText("Close");
		next.setBounds(width - 95, 180, 75, 25);

		print = new JButton("Print");
		print.setBounds(10, 180, 75, 25);
		print.addActionListener(this);

		f.add(t1); f.add(t2); f.add(t3); f.add(promoCard); f.add(next); f.add(print);

		String movie = movies.getItemAt(movie_sel);
		String lan = lang.getItemAt(lang_sel);
		String dat = date.getItemAt(date_sel);
		String tim = time.getItemAt(time_sel);

		// Final booking persistence with strict validation guard
		try {
			db.setSeats(movie, lan, dat, tim, name, seats_booked);
		} catch (IllegalStateException ise) {
			JOptionPane.showMessageDialog(f,
					ise.getMessage(),
					"Showtime Expired", JOptionPane.ERROR_MESSAGE);
			f.getContentPane().removeAll();
			sc2();
			f.revalidate();
			f.repaint();
			scene = 2;
		}
	}

	/*
	 *   Method: actionPerformed()
	 *   Description: Dispatches actions for button clicks, dropdown changes, seat selections,
	 *                and enforces showtime expiration guards at each stage.
	 */
	public void actionPerformed(ActionEvent ae) {
		// When date dropdown changes in Scene 2, dynamically refresh available showtimes
		if (ae.getSource() == date) {
			refreshTimeComboBox(true);
		}

		// If print button is clicked
		if (ae.getSource() == print) {
			PrintTicket.print();
		}

		/*
		 * Navigation: Next Button Clicked
		 */
		if (ae.getSource() == next) {
			// Scene 1 -> Scene 2 (Choosing movie and language)
			if (scene == 1) {
				movie_sel = movies.getSelectedIndex();
				lang_sel = lang.getSelectedIndex();

				if (movie_sel < 0 && lang_sel < 0) {
					JOptionPane.showMessageDialog(f, "Please Choose Movie and Language",
							"Required Fields are empty", JOptionPane.ERROR_MESSAGE);
					return;
				} else if (movie_sel < 0) {
					JOptionPane.showMessageDialog(f, "Please Choose Movie",
							"Required Field is empty", JOptionPane.ERROR_MESSAGE);
					return;
				} else if (lang_sel < 0) {
					JOptionPane.showMessageDialog(f, "Please Choose Language",
							"Required Field is empty", JOptionPane.ERROR_MESSAGE);
					return;
				}

				showPromoDialog();
				f.getContentPane().removeAll();
				sc2();
			}
			// Scene 2 -> Scene 3 (Choosing date and time)
			else if (scene == 2) {
				date_sel = date.getSelectedIndex();
				time_sel = time.getSelectedIndex();

				if (date_sel < 0 && time_sel < 0) {
					JOptionPane.showMessageDialog(f, "Please Choose Date and Time",
							"Required Fields are empty", JOptionPane.ERROR_MESSAGE);
					return;
				}
				if (date_sel < 0) {
					JOptionPane.showMessageDialog(f, "Please Choose Date",
							"Required Field is empty", JOptionPane.ERROR_MESSAGE);
					return;
				}
				if (time_sel < 0) {
					JOptionPane.showMessageDialog(f, "Please Choose Time",
							"Required Field is empty", JOptionPane.ERROR_MESSAGE);
					return;
				}

				String selDate = (String) date.getSelectedItem();
				String selTime = (String) time.getSelectedItem();

				// Guard: Check if no valid show exists
				if (selTime == null || selTime.startsWith("[No")) {
					JOptionPane.showMessageDialog(f,
							"There are no upcoming shows available for " + selDate + ".\nPlease pick another date.",
							"No Upcoming Shows", JOptionPane.WARNING_MESSAGE);
					return;
				}

				// Strict Expiration Guard before allowing seat selection
				if (DateTime.isShowtimeExpired(selDate, selTime)) {
					Database.markShowtimeExpired(movies.getItemAt(movie_sel), selDate, selTime);
					JOptionPane.showMessageDialog(f,
							"The showtime " + selTime + " (" + selDate + ") has already started or expired!\n" +
							"It is no longer available for booking. Please choose an upcoming showtime.",
							"Showtime Expired", JOptionPane.WARNING_MESSAGE);
					refreshTimeComboBox(true);
					return;
				}

				f.getContentPane().removeAll();
				sc3();
			}
			// Scene 3 -> Scene 4 (Confirming seats and finalizing booking)
			else if (scene == 3) {
				if (seats_booked.isEmpty()) {
					JOptionPane.showMessageDialog(f, "Please choose at least one seat.",
							"No Seats Chosen", JOptionPane.ERROR_MESSAGE);
					return;
				}

				// Stale Booking Guard: Validate that the show has not started while the customer had the seat screen open!
				String selDate = (String) date.getItemAt(date_sel);
				String selTime = (String) time.getItemAt(time_sel);

				if (DateTime.isShowtimeExpired(selDate, selTime)) {
					Database.markShowtimeExpired(movies.getItemAt(movie_sel), selDate, selTime);
					JOptionPane.showMessageDialog(f,
							"Booking Blocked: The show at " + selTime + " on " + selDate + " has already started while you were selecting seats!\n" +
							"Cinema policy does not allow booking tickets for past or in-progress shows.\n" +
							"Redirecting you back to select an upcoming showtime.",
							"Show Expired During Booking", JOptionPane.ERROR_MESSAGE);
					f.getContentPane().removeAll();
					sc2();
					f.revalidate();
					f.repaint();
					scene = 2;
					return;
				}

				// Show Confirmation Dialog
				StringBuilder seatsStr = new StringBuilder();
				int price = 0;
				for (String seat : seats_booked) {
					seatsStr.append(seat).append(" ");
					price += Database.price(seat);
				}
				String msg = "Are you sure you want to finalize the booking?" +
					"\nName: " + name +
					"\nMovie: " + movies.getItemAt(movie_sel) +
					"\nLanguage: " + lang.getItemAt(lang_sel) +
					"\nDate: " + selDate +
					"\nTime: " + selTime +
					"\nSeats: " + seatsStr +
					"\nPrice: Rs. " + price;

				int confirm = JOptionPane.showConfirmDialog(f,
						msg,
						"Confirm Booking?",
						JOptionPane.YES_NO_OPTION,
						JOptionPane.QUESTION_MESSAGE);
				if (confirm != JOptionPane.YES_OPTION) return;

				// Verify expiration one final time before completing
				if (DateTime.isShowtimeExpired(selDate, selTime)) {
					Database.markShowtimeExpired(movies.getItemAt(movie_sel), selDate, selTime);
					JOptionPane.showMessageDialog(f,
							"Booking Cancelled: Show at " + selTime + " has expired.",
							"Show Expired", JOptionPane.ERROR_MESSAGE);
					f.getContentPane().removeAll();
					sc2();
					f.revalidate();
					f.repaint();
					scene = 2;
					return;
				}

				f.getContentPane().removeAll();
				try {
					sc4();
				} catch (IOException ignored) { }
			}
			// Scene 4: Close button clicked
			else if (scene == 4) {
				System.exit(0);
			}

			f.revalidate();
			f.repaint();
			scene++;
		}

		/*
		 * Navigation: Back Button Clicked
		 */
		if (ae.getSource() == back) {
			f.getContentPane().removeAll();
			if (scene == 2) sc1();
			if (scene == 3) sc2();
			f.revalidate();
			f.repaint();
			scene--;
		}

		/*
		 * Seat Selection Handling
		 */
		if (seats[0][0] == null) return;
		for (int i = 0; i < seats.length; i++) {
			for (int j = 0; j < seats[i].length; j++) {
				JButton seat = seats[i][j];
				if (ae.getSource() == seat) {
					if (seat.getIcon() == seatIcons[0]) {
						seat.setIcon(seatIcons[1]);
						seats_booked.add("" + (char)(j + 65) + (i + 1));
					} else if (seat.getIcon() == seatIcons[1]) {
						seat.setIcon(seatIcons[0]);
						seats_booked.remove("" + (char)(j + 65) + (i + 1));
					}
				}
			}
		}
	}
}
