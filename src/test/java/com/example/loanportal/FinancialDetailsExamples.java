package com.example.loanportal;

import java.math.BigDecimal;
import java.util.List;

import com.example.loanportal.api.model.FinancialDetails;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * The worked examples of LP-20's test-cases.md, and ways to change one thing in the base request. A field is named as
 * the API's errors name it, such as {@code incomes[0].amount}.
 */
public final class FinancialDetailsExamples {

	/** The base request (W-1). */
	public static final String W1_REQUEST = """
			{
			  "household": { "adults": 2, "dependants": 1, "region": "NSW" },
			  "employment": "FULL_TIME",
			  "incomes": [
			    { "type": "SALARY", "amount": 3500, "frequency": "FORTNIGHTLY" },
			    { "type": "RENTAL", "amount": 450.5, "frequency": "WEEKLY" }
			  ],
			  "expenses": [ { "type": "GROCERIES", "amount": 280.50, "frequency": "WEEKLY" } ],
			  "loans": [ { "type": "CAR_LOAN", "balance": 12000, "repayment": 410.35, "frequency": "MONTHLY" } ],
			  "creditCards": [ { "limit": 5000 } ],
			  "assets": [ { "type": "SAVINGS", "value": 18250.75 } ]
			}
			""";

	/** What W-1 answers: the same, every amount with 2 decimal places. */
	public static final String W1_ANSWER = """
			{
			  "household": { "adults": 2, "dependants": 1, "region": "NSW" },
			  "employment": "FULL_TIME",
			  "incomes": [
			    { "type": "SALARY", "amount": 3500.00, "frequency": "FORTNIGHTLY" },
			    { "type": "RENTAL", "amount": 450.50, "frequency": "WEEKLY" }
			  ],
			  "expenses": [ { "type": "GROCERIES", "amount": 280.50, "frequency": "WEEKLY" } ],
			  "loans": [ { "type": "CAR_LOAN", "balance": 12000.00, "repayment": 410.35, "frequency": "MONTHLY" } ],
			  "creditCards": [ { "limit": 5000.00 } ],
			  "assets": [ { "type": "SAVINGS", "value": 18250.75 } ]
			}
			""";

	/** W-2, request and answer: only the rent, and no cards. */
	public static final String W2 = """
			{
			  "household": { "adults": 2, "dependants": 1, "region": "NSW" },
			  "employment": "FULL_TIME",
			  "incomes": [ { "type": "RENTAL", "amount": 450.50, "frequency": "WEEKLY" } ],
			  "expenses": [ { "type": "GROCERIES", "amount": 280.50, "frequency": "WEEKLY" } ],
			  "loans": [ { "type": "CAR_LOAN", "balance": 12000.00, "repayment": 410.35, "frequency": "MONTHLY" } ],
			  "creditCards": [],
			  "assets": [ { "type": "SAVINGS", "value": 18250.75 } ]
			}
			""";

	/** W-12, request and answer: a student with nothing to declare. */
	public static final String W12 = """
			{
			  "household": { "adults": 1, "dependants": 0, "region": "NSW" },
			  "employment": "NOT_EMPLOYED",
			  "incomes": [], "expenses": [], "loans": [], "creditCards": [], "assets": []
			}
			""";

	public static final List<String> LISTS = List.of("incomes", "expenses", "loans", "creditCards", "assets");

	/** Every field holding an amount, in the first entry of its list. */
	public static final List<String> AMOUNTS = List.of("incomes[0].amount", "expenses[0].amount", "loans[0].balance",
			"loans[0].repayment", "creditCards[0].limit", "assets[0].value");

	/** Every field whose value comes from a list of values. */
	public static final List<String> ENUMS = List.of("household.region", "employment", "incomes[0].type",
			"incomes[0].frequency", "expenses[0].type", "expenses[0].frequency", "loans[0].type", "loans[0].frequency",
			"assets[0].type");

	/** Reads amounts as {@code BigDecimal}: by default a JSON tree holds them as {@code double}. */
	private static final JsonMapper MAPPER = JsonMapper.builder()
		.enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS)
		.build();

	private FinancialDetailsExamples() {
	}

	public static FinancialDetails details(String json) {
		return MAPPER.readValue(json, FinancialDetails.class);
	}

	/** The base request with one field's value replaced by this JSON text, written exactly as given. */
	public static String with(String field, String json) {
		ObjectNode request = base();
		ObjectNode parent = parent(request, field);
		parent.put(name(field), "@@value@@");
		return request.toString().replace("\"@@value@@\"", json);
	}

	/** The base request without one field. */
	public static String without(String field) {
		ObjectNode request = base();
		parent(request, field).remove(name(field));
		return request.toString();
	}

	/** The base request with this list holding its first entry this many times; each asset is worth 1.00 (W-8). */
	public static String withEntries(String list, int entries) {
		ObjectNode request = base();
		parent(request, "assets[0].value").put("value", new BigDecimal("1.00"));
		repeat(request, list, entries);
		return request.toString();
	}

	/** The base request with every amount replaced by this one. */
	public static String withEveryAmount(String value) {
		return withEveryAmount(base(), value).toString();
	}

	/** The largest valid details: 20 entries in every list, every amount the largest allowed. */
	public static String largest() {
		ObjectNode request = withEveryAmount(base(), "100000000.00");
		LISTS.forEach(list -> repeat(request, list, 20));
		return request.toString();
	}

	private static ObjectNode withEveryAmount(ObjectNode request, String value) {
		for (String amount : AMOUNTS) {
			parent(request, amount).put(name(amount), new BigDecimal(value));
		}
		return request;
	}

	private static void repeat(ObjectNode request, String list, int entries) {
		JsonNode first = request.get(list).get(0);
		ArrayNode repeated = request.putArray(list);
		for (int i = 0; i < entries; i++) {
			repeated.add(first.deepCopy());
		}
	}

	private static ObjectNode base() {
		return (ObjectNode) MAPPER.readTree(W1_REQUEST);
	}

	private static ObjectNode parent(ObjectNode request, String field) {
		int dot = field.lastIndexOf('.');
		return (dot < 0) ? request
				: (ObjectNode) request.at("/" + field.substring(0, dot).replace("[0]", "/0").replace('.', '/'));
	}

	private static String name(String field) {
		return field.substring(field.lastIndexOf('.') + 1);
	}

}
