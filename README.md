# BookReviewApp

BookReviewApp is a small Java web application for browsing books, searching the catalogue, creating an account, signing in and posting book reviews. The repository contains two versions of the application so that the insecure implementation can be compared with the secure implementation.

## Requirements

- Git, to clone the repository and switch between branches.
- Java Development Kit (JDK) 17 or later.
- The SQLite JDBC driver JAR included in the repository under `lib/`.
- A web browser, such as Google Chrome.

The application uses Java's built-in `jdk.httpserver` module and does not require a separate web server.

## Project files

- `src/` contains the Java source files.
- `web/` contains the HTML pages and stylesheet.
- `lib/` contains the SQLite JDBC driver.
- `data/bookreview.db` is the SQLite database used by the application. The database and its tables are created when the application starts. If the `data` directory is missing, create it before starting the application.
- `out/` is where the compiled Java class files are stored.
- `logs/` is created automatically by the secure version when it starts.

Run the commands below from the repository's root directory in Windows PowerShell.

## Get the project

Clone the repository and move into its folder:

```powershell
git clone https://github.com/LeireMiragayaRoca/BookReviewApp.git
cd BookReviewApp
```

Check that Java is available:

```powershell
java -version
javac -version
```

## First-time setup

Before running either branch, make sure the `data` and `out` folders exist in the repository root. You only need to do this once. In PowerShell, this command creates either folder if it is missing and leaves it in place if it already exists:

```powershell
New-Item -ItemType Directory -Force -Path data, out
```

The application creates the SQLite database file and its tables when it starts. The `out` folder is used by the Java compiler for the generated class files.

## Run the Insecure version

1. In GitHub Desktop, select the `insecure` branch. Alternatively, in a terminal run:

   ```powershell
   git switch insecure
   ```

2. Compile the application:

   ```powershell
   javac --add-modules jdk.httpserver -cp "lib/*" -d out src\Main.java src\Database.java
   ```

3. Start the application:

   ```powershell
   java --add-modules jdk.httpserver -cp "out;lib/*" Main
   ```

4. Open [http://localhost:8080](http://localhost:8080) in a browser. Stop the server by pressing `Ctrl+C` in the terminal.

## Run the Secure version

1. In a terminal run:

   ```powershell
   git switch secure
   ```

2. Compile the application, including the password-hashing class:

   ```cmd
   javac --add-modules jdk.httpserver -cp "lib/*" -d out src\Main.java src\Database.java src\Pbkdf2.java
   ```

3. Start the application:

   ```cmd
   java --add-modules jdk.httpserver -cp "out;lib/*" Main
   ```

4. Open [http://localhost:8080](http://localhost:8080) in a browser. Stop the server by pressing `Ctrl+C` in the terminal.

## Database and application data

The application stores its SQLite database at `data/bookreview.db`, relative to the repository root. On startup, it creates the database tables and adds the sample books if the catalogue is empty. Register a user through the application to create an account. Reviews, accounts and books are stored in the database and remain available after the server is stopped and restarted.

Both branches use the same database path. For a clean comparison, stop the application before changing branches. If you want to test each branch with separate data rename `data/bookreview.db` between runs. That way each branch will create a new database on its next start.