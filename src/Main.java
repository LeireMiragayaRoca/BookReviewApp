import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.util.Map;
import java.util.HashMap;
import java.util.Map;

public class Main {
    public static void main(String[] args) throws IOException, SQLException {
        Database.initialize();
        Database.addBooks();

        HttpServer server = HttpServer.create(
            new InetSocketAddress("127.0.0.1", 8080), 0
        );

        server.createContext("/register", exchange -> {
            String method = exchange.getRequestMethod();
            String message = "";

            if ("POST".equals(method)) {
                String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                Map<String, String> form = parseForm(body);

                String username = form.getOrDefault("username", "").trim();
                String email = form.getOrDefault("email", "").trim();
                String password = form.getOrDefault("password", "");

                if (username.isBlank() || email.isBlank() || password.isBlank()) {
                    message = "<p>Please complete all fields.</p>";
                } else {
                    try {
                        boolean created = Database.registerUser(username, email, password);
                        message = created
                            ? "<p>Account created.</p>"
                            : "<p>That username or email is already in use.</p>";
                    } catch (SQLException e) {
                        e.printStackTrace();
                        message = "<p>Could not create the account.</p>";
                    }
                }
            } else if (!"GET".equals(method)) {
                sendResponse(exchange, 405, "text/plain; charset=UTF-8", "Method not allowed.");
                return;
            }

            String page = Files.readString(Path.of("web", "register.html"), StandardCharsets.UTF_8);
            page = page.replace("<!-- ACCOUNT_MENU -->", "<div id=\"account-menu\">Guest</div>");
            page = page.replace("<!-- FORM_MESSAGE -->", message);

            sendResponse(exchange, 200, "text/html; charset=UTF-8", page);
        });
        
        server.createContext("/", exchange -> {
            if (!exchange.getRequestURI().getPath().equals("/")) {
                sendResponse(exchange, 404, "text/plain; charset=UTF-8", "Not found.");
                return;
            }

            try {
                String page = Files.readString(Path.of("web", "index.html"), StandardCharsets.UTF_8);
                String query = getQueryParameter(exchange.getRequestURI().getRawQuery(), "q");
                page = page.replace("<!-- ACCOUNT_MENU -->", "<div id=\"account-menu\">Guest</div>");
                page = page.replace("<!-- BOOK_LIST -->", Database.getBookCards(query));
                sendResponse(exchange, 200, "text/html; charset=UTF-8", page);
            } catch (SQLException e) {
                e.printStackTrace();
                sendResponse(
                    exchange, 500, "text/plain; charset=UTF-8",
                    "Could not load the book catalogue."
                );
            }
        });
        server.start();
        System.out.println("BookReviewApp: http://localhost:8080");
    }

    private static String getQueryParameter(String query, String name) {
        if (query == null) {
            return null;
        }

        for (String part : query.split("&")) {
            String[] pair = part.split("=", 2);
            String key = URLDecoder.decode(pair[0], StandardCharsets.UTF_8);

            if (key.equals(name)) {
                String value = pair.length > 1 ? pair[1] : "";
                return URLDecoder.decode(value, StandardCharsets.UTF_8);
            }
        }

        return null;
    }

    private static void sendResponse(HttpExchange exchange, int status, String contentType, String body) throws IOException {
        byte[] response = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", contentType);
        exchange.sendResponseHeaders(status, response.length);
        exchange.getResponseBody().write(response);
        exchange.close();
    }

    private static Map<String, String> parseForm(String body) {
        Map<String, String> values = new HashMap<>();

        for (String part : body.split("&")) {
            String[] pair = part.split("=", 2);
            String key = URLDecoder.decode(pair[0], StandardCharsets.UTF_8);
            String value = pair.length > 1
                ? URLDecoder.decode(pair[1], StandardCharsets.UTF_8)
                : "";

            values.put(key, value);
        }

        return values;
    }
}