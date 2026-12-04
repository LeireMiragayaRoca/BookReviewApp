import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.FileHandler;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.logging.SimpleFormatter;

public class Main {
    
    private static final Map<String, String> sessions = new ConcurrentHashMap<>();
    private static final Logger LOGGER = Logger.getLogger(Main.class.getName());

    static {
        try {
            Files.createDirectories(Path.of("logs"));
            FileHandler fileHandler = new FileHandler("logs/bookreview.log", true);
            fileHandler.setFormatter(new SimpleFormatter());
            LOGGER.addHandler(fileHandler);
            LOGGER.setUseParentHandlers(false);
        } catch (IOException e) {
            throw new ExceptionInInitializerError(e);
        }
    }
    public static void main(String[] args) throws IOException, SQLException {
        Database.initialize();
        Database.addBooks();

        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 8080), 0);
        server.createContext("/reviews", exchange -> {
            if (!"POST".equals(exchange.getRequestMethod())) {
                sendResponse(exchange, 405, "text/plain; charset=UTF-8", "Method not allowed.");
                return;
            }

            String sessionId = getSessionId(exchange);
            String username = sessionId == null ? null : sessions.get(sessionId);

            if (username == null) {
                exchange.getResponseHeaders().set("Location", "/login");
                applySecurityHeaders(exchange);
                exchange.sendResponseHeaders(303, -1);
                exchange.close();
                return;
            }

            String body = new String(
                exchange.getRequestBody().readAllBytes(),
                StandardCharsets.UTF_8
            );
            Map<String, String> form = parseForm(body);
            int bookId;

            try {
                bookId = Integer.parseInt(form.getOrDefault("book_id", ""));
            
            } catch (NumberFormatException e) {
                LOGGER.warning("Review submission rejected: invalid book ID");
                sendResponse(exchange, 400, "text/plain; charset=UTF-8", "Invalid book ID.");
                return;
            }

            String content = form.getOrDefault("content", "").trim();
            if (content.isBlank()) {
                LOGGER.warning("Review submission rejected: empty content");
                sendResponse(exchange, 400, "text/plain; charset=UTF-8", "Review content cannot be empty.");
                return;
            }

            try {
                boolean added = Database.addReview(username, bookId, content);

                if (!added) {
                    sendResponse(exchange, 400, "text/plain; charset=UTF-8", "Could not add the review.");
                    return;
                }
                LOGGER.info("Review posted by user " + username + " for book ID " + bookId);
                exchange.getResponseHeaders().set("Location", "/book?id=" + bookId);
                applySecurityHeaders(exchange);
                exchange.sendResponseHeaders(303, -1);
                exchange.close();
            } catch (SQLException e) {
                LOGGER.log(Level.SEVERE, "Could not save review", e);
                sendResponse(exchange, 500, "text/plain; charset=UTF-8", "Could not save the review.");
            }
        });

        server.createContext("/book", exchange -> {
            if (!"GET".equals(exchange.getRequestMethod())) {
                sendResponse(exchange, 405, "text/plain; charset=UTF-8", "Method not allowed.");
                return;
            }

            String idValue = getQueryParameter(exchange.getRequestURI().getRawQuery(), "id");
            int bookId;
            try {
                bookId = Integer.parseInt(idValue);
            } catch (NumberFormatException | NullPointerException e) {
                sendResponse(exchange, 400, "text/plain; charset=UTF-8", "Invalid book ID.");
                return;
            }

            try {
                LOGGER.info("Loading book ID: " + bookId);
                String details = Database.getBookDetailsHtml(bookId);

                if (details == null) {
                    sendResponse(exchange, 404, "text/plain; charset=UTF-8", "Book not found.");
                    return;
                }

                String page = Files.readString(
                    Path.of("web", "book.html"), StandardCharsets.UTF_8
                );
                page = page.replace("<!-- ACCOUNT_MENU -->", accountMenu(exchange));
                page = page.replace("<!-- BOOK_DETAILS -->", details);
                page = page.replace("<!-- REVIEWS -->", Database.getReviewsHtml(bookId));

                String sessionId = getSessionId(exchange);
                String username = sessionId == null ? null : sessions.get(sessionId);

                String reviewForm;
                if (username == null) {
                    reviewForm = "<p class=\"message\"><a href=\"/login\">Sign in</a> to write a review.</p>";
                } else {
                    reviewForm = """
                        <form class="review-form" action="/reviews" method="post">
                            <input type="hidden" name="book_id" value="%d">
                            <label for="content">Write a review</label>
                            <textarea id="content" name="content" required></textarea>
                            <button type="submit">Post review</button>
                        </form>
                        """.formatted(bookId);
                }

                page = page.replace("<!-- REVIEW_FORM -->", reviewForm);

                sendResponse(exchange, 200, "text/html; charset=UTF-8", page);
            } catch (SQLException | IOException e) {
                LOGGER.log(Level.SEVERE, "Could not load book", e);
                sendResponse(exchange, 500, "text/plain; charset=UTF-8", "Could not load the book.");
            }
        });

        server.createContext("/login", exchange -> {
            String method = exchange.getRequestMethod();
            String message = "";

            if ("POST".equals(method)) {
                String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                Map<String, String> form = parseForm(body);

                String email = form.getOrDefault("email", "").trim();
                String password = form.getOrDefault("password", "");

                try {
                    String username = Database.authenticateUser(email, password);

                    if (username != null) {
                        LOGGER.info("Successful login for user: " + username);
                        String sessionId = UUID.randomUUID().toString();
                        sessions.put(sessionId, username);

                        exchange.getResponseHeaders().add("Set-Cookie", "BR_SESSION=" + sessionId + "; Path=/; HttpOnly; SameSite=Lax");
                        exchange.getResponseHeaders().set("Location", "/");
                        applySecurityHeaders(exchange);
                        exchange.sendResponseHeaders(303, -1);
                        exchange.close();
                        return;
                    }
                    LOGGER.warning("Failed login attempt");
                    message = "<p class=\"message message-error\">Invalid email or password.</p>";
                } catch (SQLException e) {
                    LOGGER.log(Level.SEVERE, "Could not sign in", e);
                    message = "<p class=\"message message-error\">Could not sign in.</p>";
                }
            } else if (!"GET".equals(method)) {
                sendResponse(exchange, 405, "text/plain; charset=UTF-8", "Method not allowed.");
                return;
            }

            String page = Files.readString(Path.of("web", "login.html"), StandardCharsets.UTF_8);
            page = page.replace("<!-- ACCOUNT_MENU -->", accountMenu(exchange));
            page = page.replace("<!-- FORM_MESSAGE -->", message);

            sendResponse(exchange, 200, "text/html; charset=UTF-8", page);
        });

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
                    message = "<p class=\"message message-error\">Please complete all fields.</p>";
                } else {
                    try {
                        boolean created = Database.registerUser(username, email, password);
                        if (created) {
                            LOGGER.info("New account registered: " + username);
                            String sessionId = UUID.randomUUID().toString();
                            sessions.put(sessionId, username);
                            exchange.getResponseHeaders().add("Set-Cookie", "BR_SESSION=" + sessionId + "; Path=/; HttpOnly; SameSite=Lax");
                            exchange.getResponseHeaders().set("Location", "/");
                            applySecurityHeaders(exchange);
                            exchange.sendResponseHeaders(303, -1);
                            exchange.close();
                            return;
                        }
                        LOGGER.warning("Registration rejected: duplicate username or email");
                        message = "<p class=\"message message-error\">That username or email is already in use.</p>";
                    } catch (SQLException e) {
                        LOGGER.log(Level.SEVERE, "Could not create account", e);
                        message = "<p class=\"message message-error\">Could not create the account.</p>";
                    }
                }
            } else if (!"GET".equals(method)) {
                sendResponse(exchange, 405, "text/plain; charset=UTF-8", "Method not allowed.");
                return;
            }

            String page = Files.readString(Path.of("web", "register.html"), StandardCharsets.UTF_8);
            page = page.replace("<!-- ACCOUNT_MENU -->", accountMenu(exchange));
            page = page.replace("<!-- FORM_MESSAGE -->", message);

            sendResponse(exchange, 200, "text/html; charset=UTF-8", page);
        });
        
        server.createContext("/logout", exchange -> {
            String sessionId = getSessionId(exchange);
            if (sessionId != null) {
                String username = sessions.remove(sessionId);
                if (username != null) {
                    LOGGER.info("User logged out: " + username);
                }
            }
            exchange.getResponseHeaders().add("Set-Cookie", "BR_SESSION=; Path=/; Max-Age=0; HttpOnly; SameSite=Lax");
            exchange.getResponseHeaders().set("Location", "/");
            applySecurityHeaders(exchange);
            exchange.sendResponseHeaders(303, -1);
            exchange.close();
        });

        server.createContext("/style.css", exchange -> {
            if (!"GET".equals(exchange.getRequestMethod())) {
                sendResponse(
                    exchange, 405, "text/plain; charset=UTF-8",
                    "Method not allowed."
                );
                return;
            }

            String css = Files.readString(
                Path.of("web", "style.css"),
                StandardCharsets.UTF_8
            );
            sendResponse(exchange, 200, "text/css; charset=UTF-8", css);
        });

        server.createContext("/", exchange -> {
            if (!exchange.getRequestURI().getPath().equals("/")) {
                sendResponse(exchange, 404, "text/plain; charset=UTF-8", "Not found.");
                return;
            }

            try {
                String page = Files.readString(Path.of("web", "index.html"), StandardCharsets.UTF_8);
                String query = getQueryParameter(exchange.getRequestURI().getRawQuery(), "q");
                page = page.replace("<!-- ACCOUNT_MENU -->", accountMenu(exchange));
                String searchMessage = "";
                if (query != null && !query.isBlank()) {
                    searchMessage = "<p class=\"message\">Search results for: " + Database.escapeHtml(query) + "</p>";
                }
                page = page.replace("<!-- SEARCH_MESSAGE -->", searchMessage);
                page = page.replace("<!-- BOOK_LIST -->", Database.getBookCards(query));
                sendResponse(exchange, 200, "text/html; charset=UTF-8", page);
            } catch (SQLException e) {
                LOGGER.log(Level.SEVERE, "Could not load book catalogue", e);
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

    private static void applySecurityHeaders(HttpExchange exchange) {
        exchange.getResponseHeaders().set(
            "Content-Security-Policy",
            "default-src 'self'; script-src 'self'; style-src 'self'; "
                + "img-src 'self' data:; object-src 'none'; base-uri 'self'; "
                + "frame-ancestors 'none'; form-action 'self'"
        );
        exchange.getResponseHeaders().set("X-Content-Type-Options", "nosniff");
        exchange.getResponseHeaders().set("X-Frame-Options", "DENY");
        exchange.getResponseHeaders().set("Referrer-Policy", "no-referrer");
    }

    private static void sendResponse(HttpExchange exchange, int status, String contentType, String body) throws IOException {
        applySecurityHeaders(exchange);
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

    private static String accountMenu(HttpExchange exchange) {
        String sessionId = getSessionId(exchange);
        String username = sessionId == null ? null : sessions.get(sessionId);
        if (username == null) {
            return """
                <details id="account-menu">
                    <summary>Guest</summary>
                    <nav>
                        <a href="/login">Sign in</a>
                        <a href="/register">Register</a>
                    </nav>
                </details>
                """;
        }
        return """
            <details id="account-menu">
                <summary>%s</summary>
                <nav><a href="/logout">Log out</a></nav>
            </details>
            """.formatted(Database.escapeHtml(username));
    }

    private static String getSessionId(HttpExchange exchange) {
        String cookieHeader = exchange.getRequestHeaders().getFirst("Cookie");
        if (cookieHeader == null) {
            return null;
        }
        for (String cookie : cookieHeader.split(";")) {
            String[] parts = cookie.trim().split("=", 2);
            if (parts.length == 2 && parts[0].equals("BR_SESSION")) {
                return parts[1];
            }
        }
        return null;
    }
}