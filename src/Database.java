import java.security.GeneralSecurityException;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

public class Database {
    private static final String DATABASE_URL =
            "jdbc:sqlite:data/bookreview.db";

    public static Connection connect() throws SQLException {
        Connection connection = DriverManager.getConnection(DATABASE_URL);

        try (Statement statement = connection.createStatement()) {
            statement.execute("PRAGMA foreign_keys = ON");
        }
        return connection;
    }

    public static void initialize() throws SQLException {
        try (Connection connection = connect();
            Statement statement = connection.createStatement()) {
                statement.execute("""
                    CREATE TABLE IF NOT EXISTS Users (
                        user_id INTEGER PRIMARY KEY,
                        username TEXT NOT NULL UNIQUE,
                        email TEXT NOT NULL UNIQUE,
                        password_hash TEXT NOT NULL
                    )
                    """);
                statement.execute("""
                    CREATE TABLE IF NOT EXISTS Books (
                        book_id INTEGER PRIMARY KEY,
                        title TEXT NOT NULL,
                        author TEXT NOT NULL,
                        description TEXT
                    )
                    """);
                statement.execute("""
                    CREATE TABLE IF NOT EXISTS Reviews (
                        review_id INTEGER PRIMARY KEY,
                        user_id INTEGER NOT NULL,
                        book_id INTEGER NOT NULL,
                        content TEXT NOT NULL,
                        created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
                        FOREIGN KEY (user_id) REFERENCES Users(user_id),
                        FOREIGN KEY (book_id) REFERENCES Books(book_id)
                    )
                    """);
            System.out.println("Database and tables created successfully.");
        }
    }

    public static void addBooks() throws SQLException {
        try (Connection connection = connect();
            Statement statement = connection.createStatement();
            ResultSet resultSet = statement.executeQuery("SELECT COUNT(*) FROM Books")) {
            resultSet.next();

            // Keep the sample data from being inserted again on later runs.
            if (resultSet.getInt(1) > 0) {
                return;
            }
        }

        String[][] books = {
            // Description source: Penguin, Anne of Green Gables
            // https://www.penguinrandomhouse.com/books/836122/anne-of-green-gables-by-l-m-montgomery/
            {"Anne of Green Gables", "Lucy Maud Montgomery", "Imaginative, irrepressible, and always getting into scrapes, no one quite knows what to make of the red-haired orphan Anne when she arrives in Avonlea to live at Green Gables."},
            // Description source: Penguin, Anne of Avonlea
            // https://www.penguin.co.uk/books/59909/anne-of-avonlea-by-montgomery-l-m/9780241736425
            {"Anne of Avonlea", "Lucy Maud Montgomery", "Now Anne is half past sixteen and she's ready to begin a new life teaching in her old school."},
            // Description source: Penguin, Anne of the Island
            // https://www.penguin.co.uk/books/133348/anne-of-the-island-by-montgomery-l-m/9780241736630
            {"Anne of the Island", "Lucy Maud Montgomery", "As her childhood friends get married and move away, Anne too leaves Prince Edward Island for college in Kingsport."},
            // Description source: Simon & Schuster, City of Bones
            // https://www.simonandschuster.com/books/City-of-Bones/Cassandra-Clare/The-Mortal-Instruments/9781416914280
            {"City of Bones", "Cassandra Clare", "A simple night out with her best friend, Simon, transforms into a nightmare when fifteen-year-old Clary Fray witnesses a murder at the Pandemonium Club."},
            // Description source: Simon & Schuster, City of Ashes
            // https://www.simonandschuster.com/books/City-of-Ashes/Cassandra-Clare/The-Mortal-Instruments/9781481455978
            {"City of Ashes", "Cassandra Clare", "Clary Fray just wishes that her life would go back to normal. But what’s normal when you’re a demon-slaying Shadowhunter, your mother is in a magically induced coma, and you can suddenly see Downworlders like werewolves, vampires, and faeries?"},
            // Description source: Simon & Schuster, City of Glass
            // https://www.simonandschuster.com/books/City-of-Glass/Cassandra-Clare/The-Mortal-Instruments/9781481455985
            {"City of Glass", "Cassandra Clare", "To save her mother’s life, Clary must travel to the City of Glass, the ancestral home of the Shadowhunters—never mind that entering the city without permission is against the Law, and breaking the Law could mean death."}
        };
        String sql = "INSERT INTO Books (title, author, description) VALUES (?, ?, ?)";

        try (Connection connection = connect();
            PreparedStatement statement = connection.prepareStatement(sql)) {
            for (String[] book : books) {
                statement.setString(1, book[0]);
                statement.setString(2, book[1]);
                statement.setString(3, book[2]);
                statement.executeUpdate();
            }
        }
    }

    public static String getBookCards(String searchTerm) throws SQLException {
        String sql = "SELECT book_id, title, author FROM Books";

        boolean hasSearch = searchTerm != null && !searchTerm.isBlank();
        if (hasSearch) {
            sql += " WHERE title LIKE ? OR author LIKE ?";
        }
        sql += " ORDER BY title";

        StringBuilder html = new StringBuilder();

        try (Connection connection = connect();
            PreparedStatement statement = connection.prepareStatement(sql)) {

            if (hasSearch) {
                String pattern = "%" + searchTerm + "%";
                statement.setString(1, pattern);
                statement.setString(2, pattern);
            }

            try (ResultSet resultSet = statement.executeQuery()) {
                while (resultSet.next()) {
                    html.append("<li class=\"book-card\"><a href=\"/book?id=")
                        .append(resultSet.getInt("book_id"))
                        .append("\"><h2>")
                        .append(escapeHtml(resultSet.getString("title")))
                        .append("</h2><p>Author: ")
                        .append(escapeHtml(resultSet.getString("author")))
                        .append("</p></a></li>");
                }
            }
        }

        if (html.length() == 0) {
            return "<li class=\"empty-state\">No books found.</li>";
        }

        return html.toString();
    }

    public static String getBookDetailsHtml(int bookId) throws SQLException {
        String sql = """
            SELECT title, author, description
            FROM Books
            WHERE book_id = ?
            """;

        try (Connection connection = connect();
            PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, bookId);

            try (ResultSet resultSet = statement.executeQuery()) {
                if (resultSet.next()) {
                    return "<h1>" + escapeHtml(resultSet.getString("title")) + "</h1>"
                        + "<p>Author: " + escapeHtml(resultSet.getString("author")) + "</p>"
                        + "<p>" + escapeHtml(resultSet.getString("description")) + "</p>";
                }
            }
        }
        return null;
    }

    public static boolean addReview(String username, int bookId, String content) throws SQLException {
        String sql = """
            INSERT INTO Reviews (user_id, book_id, content)
            SELECT user_id, ?, ?
            FROM Users
            WHERE username = ?
            """;

        try (Connection connection = connect();
            PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, bookId);
            statement.setString(2, content);
            statement.setString(3, username);

            return statement.executeUpdate() == 1;
        }
    }

    public static String getReviewsHtml(int bookId) throws SQLException {
        String sql = """
            SELECT Users.username, Reviews.content, Reviews.created_at
            FROM Reviews
            JOIN Users ON Reviews.user_id = Users.user_id
            WHERE Reviews.book_id = ?
            ORDER BY Reviews.created_at DESC
            """;

        StringBuilder html = new StringBuilder();

        try (Connection connection = connect();
            PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, bookId);

            try (ResultSet resultSet = statement.executeQuery()) {
                while (resultSet.next()) {
                    html.append("<li class=\"review-card\"><strong class=\"review-author\">")
                        .append(escapeHtml(resultSet.getString("username")))
                        .append("</strong> - ")
                        .append(escapeHtml(resultSet.getString("created_at")))
                        .append("<p>")
                        .append(escapeHtml(resultSet.getString("content")))
                        .append("</p></li>");
                }
            }
        }

        if (html.length() == 0) {
            return "<li class=\"empty-state\">No reviews yet.</li>";
        }
        return html.toString();
    }
    
    public static String escapeHtml(String value) {
        if (value == null) {
            return "";
        }

        return value
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&#x27;");
    }

    public static boolean registerUser(String username, String email, String password) throws SQLException {
        String sql = """
            INSERT INTO Users (username, email, password_hash)
            VALUES (?, ?, ?)
            """;

        String passwordHash;
        try {
            passwordHash = Pbkdf2.hash(password.toCharArray());
        } catch (GeneralSecurityException e) {
            throw new SQLException("Could not hash password.", e);
        }
        
        try (Connection connection = connect();
            PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, username);
            statement.setString(2, email);
            statement.setString(3, passwordHash);

            statement.executeUpdate();
            return true;
        } catch (SQLException e) {
            if (e.getMessage() != null
                    && e.getMessage().contains("UNIQUE constraint failed")) {
                return false;
            }
            throw e;
        }
    }

    public static String authenticateUser(String email, String password) throws SQLException {
        String sql = """
            SELECT username, password_hash
            FROM Users
            WHERE email = ?
            """;

        try (Connection connection = connect();
            PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, email);

            try (ResultSet resultSet = statement.executeQuery()) {
                if (resultSet.next()) {
                    try {
                        boolean passwordMatches = Pbkdf2.verify(
                            password.toCharArray(),
                            resultSet.getString("password_hash")
                        );

                        if (passwordMatches) {
                            return resultSet.getString("username");
                        }
                    } catch (GeneralSecurityException e) {
                        throw new SQLException("Could not verify password.", e);
                    }
                }
            }
        }
        return null;
    }

    public static void main(String[] args) {
        try {
            initialize();
            addBooks();
        } catch (SQLException e) {
            System.out.println("Could not initialise the database.");
            e.printStackTrace();
        }
    }
}
