package de.manator.mypermissions.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.net.ServerSocket;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Sends real HTTP requests to the web interface. The tests of the platforms use it too.
 */
public class WebClient implements AutoCloseable {

	/** The port that the web interface has to use */
	public final int port;

	/** The config.yml that the web interface needs */
	public final String config;

	final String url;
	String cookie;

	private final HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
	private final Runnable settle;

	/**
	 * @param settle Waits until the changes made before are applied to all players
	 */
	public WebClient(Runnable settle) throws IOException {
		try (ServerSocket socket = new ServerSocket(0)) {
			port = socket.getLocalPort();
		}
		this.settle = settle;
		url = "http://127.0.0.1:" + port;
		config = """
				Web-Username: marc
				Web-Password: secret
				Webserver-Port: %d
				Webserver-Enabled: true
				""".formatted(port);
	}

	@Override
	public void close() {
		client.close();
	}

	public HttpResponse<String> send(HttpRequest.Builder request) throws Exception {
		if (cookie != null) {
			request.header("Cookie", cookie);
		}
		return client.send(request.timeout(Duration.ofSeconds(10)).build(), BodyHandlers.ofString());
	}

	public HttpResponse<String> get(String path) throws Exception {
		return send(HttpRequest.newBuilder(URI.create(url + path)));
	}

	/** Sends a form. The fields are given as name, value, name, value... */
	public HttpResponse<String> post(String path, String... fields) throws Exception {
		StringBuilder body = new StringBuilder();
		for (int i = 0; i < fields.length; i += 2) {
			body.append(i == 0 ? "" : "&").append(fields[i]).append('=')
					.append(URLEncoder.encode(fields[i + 1], StandardCharsets.UTF_8));
		}
		return send(HttpRequest.newBuilder(URI.create(url + path))
				.header("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8")
				.POST(BodyPublishers.ofString(body.toString())));
	}

	/** Sends a form that changes something, waits until the players are updated and opens the next page */
	public HttpResponse<String> change(String path, String... fields) throws Exception {
		HttpResponse<String> response = post(path, fields);
		settle.run();
		return follow(response);
	}

	/**
	 * Reloads all files. The answer waits for the main thread, which is the one of the test.
	 * 
	 * @param tick Does what the main thread has to do
	 */
	public HttpResponse<String> reload(Runnable tick) throws Exception {
		CompletableFuture<HttpResponse<String>> response = client.sendAsync(HttpRequest.newBuilder(URI.create(url + "/settings/reload"))
				.header("Cookie", cookie).timeout(Duration.ofSeconds(10)).POST(BodyPublishers.noBody()).build(), BodyHandlers.ofString());
		while (!response.isDone()) {
			tick.run();
			Thread.sleep(5);
		}
		return follow(response.get());
	}

	public HttpResponse<String> follow(HttpResponse<String> response) throws Exception {
		assertEquals(303, response.statusCode());
		return get(response.headers().firstValue("Location").orElseThrow());
	}

	public static void assertNotice(String kind, String text, HttpResponse<String> response) {
		Matcher notice = Pattern.compile("<p class=\"notice (\\w+)\" role=\"\\w+\">([^<]*)</p>").matcher(response.body());
		assertTrue(notice.find(), "The page has no notice");
		assertEquals(kind, notice.group(1));
		assertTrue(notice.group(2).contains(text), notice.group(2));
	}

	/** Logs in with the name and password of {@link #config} */
	public void login() throws Exception {
		HttpResponse<String> response = post("/login", "username", "marc", "password", "secret");
		assertEquals(303, response.statusCode());
		assertEquals("/", response.headers().firstValue("Location").orElseThrow());
		cookie = response.headers().firstValue("Set-Cookie").orElseThrow().split(";")[0];
	}

	public static void assertLoginRequired(HttpResponse<String> response) {
		assertEquals(303, response.statusCode());
		assertEquals("/login", response.headers().firstValue("Location").orElseThrow());
	}
}
