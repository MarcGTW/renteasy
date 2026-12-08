// Properties: RentEasy real estate entity CRUD, adapted from Notes.java.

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
@RequestMapping("/properties")
public class Properties {

	private final Db db;

	Properties(Db db) {
		this.db = db;
	}

	private static Map<String, Object> toJson(Map<String, Object> row) {
		var out = new LinkedHashMap<String, Object>();
		out.put("id", row.get("id"));
		out.put("title", row.get("title"));
		out.put("address", row.get("address"));
		out.put("price", row.get("price"));
		out.put("type", row.get("type"));
		out.put("rooms", row.get("rooms"));
		out.put("area", row.get("area"));
		out.put("rating", row.get("rating"));
		out.put("agentName", row.get("agent_name"));
		out.put("agentPhone", row.get("agent_phone"));
		out.put("imageInitials", row.get("image_initials"));
		out.put("imageUrl", row.get("image_url"));
		out.put("createdAt", row.get("created_at"));
		return out;
	}

	private Map<String, Object> find(long userId, long id) {
		var rows = db.jdbc.queryForList(
				"SELECT * FROM properties WHERE id = ? AND (user_id IS NULL OR user_id = ?)",
				id, userId);
		if (rows.isEmpty()) throw Errors.notFound("Property not found");
		return rows.get(0);
	}

	/** GET /properties?page=1&limit=20&search=  -> {items, page, limit, total} */
	@GetMapping
	public Map<String, Object> list(@RequestAttribute("userId") long userId,
			@RequestParam(defaultValue = "") String page,
			@RequestParam(defaultValue = "") String limit,
			@RequestParam(defaultValue = "") String search) {
		int pageN = Math.max(parseIntOr(page, 1), 1);
		int limitN = Math.min(Math.max(parseIntOr(limit, 20), 1), 100);

		String where = "(user_id IS NULL OR user_id = ?) AND search_text LIKE ?";
		String like = "%" + search.trim().toLowerCase(Locale.ROOT) + "%";

		int total = db.jdbc.queryForObject(
				"SELECT COUNT(*) FROM properties WHERE " + where,
				Integer.class, userId, like);
		List<Map<String, Object>> rows = db.jdbc.queryForList(
				"SELECT * FROM properties WHERE " + where
						+ " ORDER BY id ASC LIMIT ? OFFSET ?",
				userId, like, limitN, (pageN - 1) * limitN);

		return Map.of(
				"items", rows.stream().map(Properties::toJson).toList(),
				"page", pageN,
				"limit", limitN,
				"total", total);
	}

	private record ParsedProperty(String title, String address, double price, String type,
			int rooms, double area, double rating, String agentName, String agentPhone,
			String imageInitials, String imageUrl, String searchText) {}

	private static ParsedProperty validate(Map<String, Object> body) {
		String title = Errors.stringField(body, "title");
		if (title == null) throw Errors.validation("title is required");

		String address = optString(body, "address", "");
		double price = optDouble(body, "price", 0.0, 0.0, null);
		String type = optString(body, "type", "Аренда");
		int rooms = optInt(body, "rooms", 1, 0);
		double area = optDouble(body, "area", 0.0, 0.0, null);
		double rating = optDouble(body, "rating", 0.0, 0.0, 5.0);
		String agentName = optString(body, "agentName", "");
		String agentPhone = optString(body, "agentPhone", "");
		String imageInitials = optString(body, "imageInitials", "");

		Object rawImageUrl = body.get("imageUrl");
		if (rawImageUrl != null && !(rawImageUrl instanceof String)) {
			throw Errors.validation("imageUrl must be a string or null");
		}
		String imageUrl = (String) rawImageUrl;
		String searchText = (title + " " + address + " " + type + " " + agentName)
				.toLowerCase(Locale.ROOT);

		return new ParsedProperty(title, address, price, type, rooms, area, rating,
				agentName, agentPhone, imageInitials, imageUrl, searchText);
	}

	/** POST /properties -> 201 property */
	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	public Map<String, Object> create(@RequestAttribute("userId") long userId,
			@RequestBody Map<String, Object> body) {
		var p = validate(body);
		long id = db.insert(
				"INSERT INTO properties (user_id, title, address, price, type, rooms, "
						+ "area, rating, agent_name, agent_phone, image_initials, "
						+ "image_url, search_text, created_at) "
						+ "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
				userId, p.title(), p.address(), p.price(), p.type(), p.rooms(),
				p.area(), p.rating(), p.agentName(), p.agentPhone(),
				p.imageInitials(), p.imageUrl(), p.searchText(), Db.nowIso());
		return toJson(find(userId, id));
	}

	/** GET /properties/{id} -> 200 property | 404 */
	@GetMapping("/{id}")
	public Map<String, Object> get(@RequestAttribute("userId") long userId,
			@PathVariable long id) {
		return toJson(find(userId, id));
	}

	/** PUT /properties/{id} -> 200 updated property | 400 | 404 */
	@PutMapping("/{id}")
	public Map<String, Object> update(@RequestAttribute("userId") long userId,
			@PathVariable long id, @RequestBody Map<String, Object> body) {
		find(userId, id);
		var p = validate(body);
		db.jdbc.update(
				"UPDATE properties SET title = ?, address = ?, price = ?, type = ?, "
						+ "rooms = ?, area = ?, rating = ?, agent_name = ?, "
						+ "agent_phone = ?, image_initials = ?, image_url = ?, "
						+ "search_text = ? WHERE id = ?",
				p.title(), p.address(), p.price(), p.type(), p.rooms(), p.area(),
				p.rating(), p.agentName(), p.agentPhone(), p.imageInitials(),
				p.imageUrl(), p.searchText(), id);
		return toJson(find(userId, id));
	}

	/** DELETE /properties/{id} -> 204 | 404 */
	@DeleteMapping("/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void delete(@RequestAttribute("userId") long userId,
			@PathVariable long id) {
		find(userId, id);
		db.jdbc.update("DELETE FROM properties WHERE id = ?", id);
	}

	private static String optString(Map<String, Object> body, String key, String fallback) {
		if (!body.containsKey(key) || body.get(key) == null) return fallback;
		if (!(body.get(key) instanceof String s)) {
			throw Errors.validation(key + " must be a string");
		}
		return s.trim();
	}

	private static double optDouble(Map<String, Object> body, String key, double fallback,
			double min, Double max) {
		if (!body.containsKey(key) || body.get(key) == null) return fallback;
		if (!(body.get(key) instanceof Number n)) {
			throw Errors.validation(key + " must be a number");
		}
		double v = n.doubleValue();
		if (v < min || (max != null && v > max)) {
			throw Errors.validation(key + " is out of range");
		}
		return v;
	}

	private static int optInt(Map<String, Object> body, String key, int fallback, int min) {
		if (!body.containsKey(key) || body.get(key) == null) return fallback;
		if (!(body.get(key) instanceof Number n)) {
			throw Errors.validation(key + " must be an integer");
		}
		double d = n.doubleValue();
		if (d != Math.rint(d) || d < min) {
			throw Errors.validation(key + " must be an integer >= " + min);
		}
		return n.intValue();
	}

	private static int parseIntOr(String value, int fallback) {
		try {
			return Integer.parseInt(value);
		} catch (NumberFormatException e) {
			return fallback;
		}
	}
}
