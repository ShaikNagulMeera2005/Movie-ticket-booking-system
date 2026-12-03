import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;

/*
 *	Class for getting array of future dates and showtimes,
 *  with automatic showtime expiration based on current date and time.
 */
public class DateTime {
	// Standard showtimes as requested: 9:30 AM, 12:30 PM, 3:30 PM, 6:30 PM, 9:30 PM
	public static final String[] DEFAULT_TIMES = new String[]{
		"09:30 AM", "12:30 PM", "03:30 PM", "06:30 PM", "09:30 PM"
	};

	// Fallback classic 24-hr showtimes for backward compatibility
	public static final String[] CLASSIC_TIMES = new String[]{
		"07:00", "10:15", "13:30", "16:45", "20:00", "23:00"
	};

	private static final String[] MONTHS = {
		"Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"
	};

	/*
	 *	Method: getDates
	 *	Parameters: int noOfDays - number of future dates to return
	 *	Return type: String[]
	 *	Description: Returns array of dates formatted like "Mon Nov 23 2026"
	 */
	public static String[] getDates(int noOfDays) {
		String[] dates = new String[noOfDays];
		Calendar c = Calendar.getInstance();
		for (int i = 0; i < noOfDays; i++) {
			String date = c.getTime().toString();
			date = date.substring(0, 10) + " " + date.substring(date.length() - 4);
			dates[i] = date;
			c.add(Calendar.DATE, 1);
		}
		return dates;
	}

	/*
	 *	Method: getCurrentDateString
	 *	Return type: String - formatted like "Mon Nov 23 2026"
	 */
	public static String getCurrentDateString() {
		Calendar c = Calendar.getInstance();
		String date = c.getTime().toString();
		return date.substring(0, 10) + " " + date.substring(date.length() - 4);
	}

	/*
	 *	Method: isToday
	 *	Parameters: String dateStr
	 *	Description: Checks whether dateStr matches today's date string.
	 */
	public static boolean isToday(String dateStr) {
		if (dateStr == null) return false;
		return dateStr.trim().equalsIgnoreCase(getCurrentDateString().trim());
	}

	/*
	 *	Method: parseHourAndMinute
	 *	Parameters: String timeStr (e.g. "09:30 AM", "9:30 AM", "12:30 PM", "13:30")
	 *	Returns: int[] {hour24, minute} or null if cannot parse
	 */
	public static int[] parseHourAndMinute(String timeStr) {
		if (timeStr == null || timeStr.trim().isEmpty()) return null;
		String s = timeStr.trim().toUpperCase();
		boolean isPM = s.contains("PM");
		boolean isAM = s.contains("AM");

		s = s.replace("AM", "").replace("PM", "").trim();
		String[] parts = s.split(":");
		if (parts.length < 2) return null;

		try {
			int h = Integer.parseInt(parts[0].trim());
			int m = Integer.parseInt(parts[1].trim());

			if (isPM && h < 12) {
				h += 12;
			} else if (isAM && h == 12) {
				h = 0;
			}
			return new int[]{h, m};
		} catch (NumberFormatException e) {
			return null;
		}
	}

	/*
	 *	Method: getShowCalendar
	 *	Parameters: String dateStr (e.g. "Mon Nov 23 2026"), String timeStr (e.g. "09:30 AM")
	 *	Returns: Calendar set to exact show date & time, or null if unparseable
	 */
	public static Calendar getShowCalendar(String dateStr, String timeStr) {
		if (dateStr == null || timeStr == null) return null;
		int[] hm = parseHourAndMinute(timeStr);
		if (hm == null) return null;

		String[] dateTokens = dateStr.trim().split("\\s+");
		// Expected format: "Mon Nov 23 2026" (tokens: [0]=Mon, [1]=Nov, [2]=23, [3]=2026)
		if (dateTokens.length < 4) return null;

		String monthStr = dateTokens[1];
		int monthIdx = -1;
		for (int i = 0; i < MONTHS.length; i++) {
			if (MONTHS[i].equalsIgnoreCase(monthStr)) {
				monthIdx = i;
				break;
			}
		}
		if (monthIdx == -1) return null;

		try {
			int day = Integer.parseInt(dateTokens[2]);
			int year = Integer.parseInt(dateTokens[3]);

			Calendar cal = Calendar.getInstance();
			cal.set(Calendar.YEAR, year);
			cal.set(Calendar.MONTH, monthIdx);
			cal.set(Calendar.DAY_OF_MONTH, day);
			cal.set(Calendar.HOUR_OF_DAY, hm[0]);
			cal.set(Calendar.MINUTE, hm[1]);
			cal.set(Calendar.SECOND, 0);
			cal.set(Calendar.MILLISECOND, 0);
			return cal;
		} catch (Exception e) {
			return null;
		}
	}

	/*
	 *	Method: getShowDate
	 *	Parameters: String dateStr, String timeStr
	 *	Returns: java.util.Date for MongoDB storage
	 */
	public static Date getShowDate(String dateStr, String timeStr) {
		Calendar cal = getShowCalendar(dateStr, timeStr);
		return cal != null ? cal.getTime() : new Date();
	}

	/*
	 *	Method: isShowtimeExpired
	 *	Parameters: String dateStr, String timeStr
	 *	Returns: boolean - true if the show has already started/passed; false if upcoming
	 */
	public static boolean isShowtimeExpired(String dateStr, String timeStr) {
		if (dateStr == null || timeStr == null) return false;
		Calendar showCal = getShowCalendar(dateStr, timeStr);
		if (showCal == null) return false;

		Calendar now = Calendar.getInstance();
		// Show has expired if current time is equal to or after the show's start time
		return !now.before(showCal);
	}

	/*
	 *	Method: getTimes
	 *	Parameters: String date - the date for whom the showtimes are to be shown
	 *	Return type: String[]
	 *	Desc: Returns only upcoming, unexpired showtimes. If the date is today,
	 *        all showtimes that have already passed are automatically filtered out.
	 *        If the date is in the past, returns empty array.
	 *        Only upcoming future shows (e.g. 12:30 PM, 03:30 PM, 06:30 PM, 09:30 PM) are returned.
	 */
	public static String[] getTimes(String date) {
		if (date == null) return DEFAULT_TIMES.clone();

		List<String> validTimes = new ArrayList<>();
		for (String t : DEFAULT_TIMES) {
			if (!isShowtimeExpired(date, t)) {
				validTimes.add(t);
			}
		}

		return validTimes.toArray(new String[0]);
	}

	/*
	 *	Method: filterTimes
	 *	Parameters: String date, String[] candidateTimes
	 *	Returns: String[] containing only upcoming showtimes from candidateTimes
	 */
	public static String[] filterTimes(String date, String[] candidateTimes) {
		if (candidateTimes == null) return new String[0];
		if (date == null) return candidateTimes.clone();

		List<String> valid = new ArrayList<>();
		for (String t : candidateTimes) {
			if (!isShowtimeExpired(date, t)) {
				valid.add(t);
			}
		}
		return valid.toArray(new String[0]);
	}
}
