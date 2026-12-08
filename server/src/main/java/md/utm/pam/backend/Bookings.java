// Bookings: RentEasy viewing bookings CRUD, scoped per user (copy of Notes.java).

package md.utm.pam.backend;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/bookings")
public class Bookings {

	private final Db db;

	Bookings(Db db) {
		this.db = db;
	}

	private static Map<String, Object> toJson(Map<String, Object> row) {
		var out = new LinkedHashMap<String, Object>();
		out.put("id", row.get("id"));
		out.put("propertyId", row.get("property_id"));
		out.put("propertyTitle", row.get("property_title"));
		out.put("name", row.get("name"));
		out.put("phone", row.get("phone"));
		out.put("date", row.get("date"));
		out.put("time", row.get("time"));
		out.put("status", row.get("status"));
		out.put("createdAt", row.get("created_at"));
		return out;
	}

	private Map<String, Object> find(long userId, long id) {
		var rows = db.jdbc.queryForList(
				"SELECT * FROM bookings WHERE id = ? AND user_id = ?", id, userId);
		if (rows.isEmpty()) throw Errors.notFound("Booking not found");
		return rows.get(0);
	}

	/** GET /bookings?page=1&limit=20&search=  -> {items, page, limit, total} */
	@GetMapping
	public Map<String, Object> list(@RequestAttribute("userId") long userId,
			@RequestParam(defaultValue = "") String page,
			@RequestParam(defaultValue = "") String limit,
			@RequestParam(defaultValue = "") String search) {
		int pageN = Math.max(parseIntOr(page, 1), 1);
		int limitN = Math.min(Math.max(parseIntOr(limit, 20), 1), 100);

		String where = "user_id = ? AND search_text LIKE ?";
		String like = "%" + search.trim().toLowerCase(Locale.ROOT) + "%";

		int total = db.jdbc.queryForObject(
				"SELECT COUNT(*) FROM bookings WHERE " + where,
				Integer.class, userId, like);
		List<Map<String, Object>> rows = db.jdbc.queryForList(
				"SELECT * FROM bookings WHERE " + where
						+ " ORDER BY id DESC LIMIT ? OFFSET ?",
				userId, like, limitN, (pageN - 1) * limitN);

		return Map.of(
				"items", rows.stream().map(Bookings::toJson).toList(),
				"page", pageN,
				"limit", limitN,
				"total", total);
	}

	private record ParsedBooking(Long propertyId, String propertyTitle, String name,
			String phone, String date, String time, String status, String searchText) {}

	private ParsedBooking validate(long userId, Map<String, Object> body) {
		Long propertyId = null;
		Object rawPropId = body.get("propertyId");
		if (rawPropId != null) {
			if (!(rawPropId instanceof Number n)
					|| n.doubleValue() != Math.rint(n.doubleValue())) {
				throw Errors.validation("propertyId must be an integer or null");
			}
			propertyId = n.longValue();
			var prop = db.jdbc.queryForList(
					"SELECT 1 FROM properties WHERE id = ? AND (user_id IS NULL OR user_id = ?)",
					propertyId, userId);
			if (prop.isEmpty()) throw Errors.validation("propertyId does not exist");
		}

		String propertyTitle = Errors.stringField(body, "propertyTitle");
		if (propertyTitle == null) throw Errors.validation("propertyTitle is required");
		String name = Errors.stringField(body, "name");
		if (name == null) throw Errors.validation("name is required");
		String phone = Errors.stringField(body, "phone");
		if (phone == null) throw Errors.validation("phone is required");

		String date = optString(body, "date", "");
		String time = optString(body, "time", "");
		String status = optString(body, "status", "Ожидает");
		String searchText = (propertyTitle + " " + name + " " + status)
				.toLowerCase(Locale.ROOT);

		return new ParsedBooking(propertyId, propertyTitle, name, phone, date, time,
				status, searchText);
	}

	/** POST /bookings -> 201 booking */
	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	public Map<String, Object> create(@RequestAttribute("userId") long userId,
			@RequestBody Map<String, Object> body) {
		var b = validate(userId, body);
		long id = db.insert(
				"INSERT INTO bookings (user_id, property_id, property_title, name, "
						+ "phone, date, time, status, search_text, created_at) "
						+ "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
				userId, b.propertyId(), b.propertyTitle(), b.name(), b.phone(),
				b.date(), b.time(), b.status(), b.searchText(), Db.nowIso());
		return toJson(find(userId, id));
	}

	/** GET /bookings/{id} -> 200 booking | 404 */
	@GetMapping("/{id}")
	public Map<String, Object> get(@RequestAttribute("userId") long userId,
			@PathVariable long id) {
		return toJson(find(userId, id));
	}

	/** PUT /bookings/{id} -> 200 updated booking | 400 | 404 */
	@PutMapping("/{id}")
	public Map<String, Object> update(@RequestAttribute("userId") long userId,
			@PathVariable long id, @RequestBody Map<String, Object> body) {
		find(userId, id);
		var b = validate(userId, body);
		db.jdbc.update(
				"UPDATE bookings SET property_id = ?, property_title = ?, name = ?, "
						+ "phone = ?, date = ?, time = ?, status = ?, search_text = ? "
						+ "WHERE id = ?",
				b.propertyId(), b.propertyTitle(), b.name(), b.phone(), b.date(),
				b.time(), b.status(), b.searchText(), id);
		return toJson(find(userId, id));
	}

	/** DELETE /bookings/{id} -> 204 | 404 */
	@DeleteMapping("/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void delete(@RequestAttribute("userId") long userId,
			@PathVariable long id) {
		find(userId, id);
		db.jdbc.update("DELETE FROM bookings WHERE id = ?", id);
	}

	private static String optString(Map<String, Object> body, String key, String fallback) {
		if (!body.containsKey(key) || body.get(key) == null) return fallback;
		if (!(body.get(key) instanceof String s)) {
			throw Errors.validation(key + " must be a string");
		}
		return s.trim();
	}

	private static int parseIntOr(String value, int fallback) {
		try {
			return Integer.parseInt(value);
		} catch (NumberFormatException e) {
			return fallback;
		}
	}
}
