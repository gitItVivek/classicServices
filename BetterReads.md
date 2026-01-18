# **BetterReads + Elasticsearch Integration - Complete Guide**

---

## **What We Built**

We took your existing BetterReads application (a GoodReads clone) that was using **PostgreSQL** for everything and added **Elasticsearch** as a powerful search engine on top of it. Think of it like this: PostgreSQL is your filing cabinet where you carefully store all your documents, and Elasticsearch is like having Google search installed inside that filing cabinet - making it lightning fast to find what you need.

---

## **The Problem We Were Solving**

### **Before Elasticsearch:**

Your app had books, authors, categories, reviews, publishers, and platforms all stored in PostgreSQL. When a user searched for a book, you were using SQL queries like:

```sql
SELECT * FROM books WHERE title LIKE '%space%'
```

**This had serious problems:**

1. **Slow Performance**: When you have millions of books, searching with `LIKE` queries scans through every single row. It's like flipping through every page of a phone book to find one name.

2. **No Fuzzy Matching**: If a user types "Azimov" (typo) instead of "Asimov", they get zero results. The search is too strict.

3. **Limited Search**: You couldn't easily search across multiple fields at once. Want to find "books about space written by authors like Asimov in the Science Fiction category with good reviews"? Nearly impossible with simple SQL.

4. **No Relevance Ranking**: All results come back in random order or by ID. There's no way to show "most relevant" results first.

5. **Can't Search Nested Data Well**: Searching for "books where ANY review mentions 'masterpiece' AND has rating > 4" requires complex SQL joins that are slow and messy.

### **After Elasticsearch:**

Now when users search, the query goes to Elasticsearch instead of PostgreSQL. Elasticsearch is built specifically for search and handles all these problems beautifully. It's fast (milliseconds even with millions of records), handles typos automatically, ranks results by relevance, and can search across multiple fields and nested objects with ease.

---

## **The Architecture: How Both Systems Work Together**

### **The Two-Database Approach:**

We're using **both** PostgreSQL and Elasticsearch, but for different purposes:

**PostgreSQL (The Source of Truth):**
- Stores all your data permanently
- Handles all CREATE, UPDATE, DELETE operations
- Maintains data integrity with foreign keys and constraints
- Used when you need the complete, authoritative record of a book

**Elasticsearch (The Search Engine):**
- Stores a **copy** of your data optimized for search
- Handles all SEARCH operations
- Returns results in milliseconds
- Can search across multiple fields, handle typos, rank by relevance

### **The Data Flow:**

**When Creating a Book:**
```
User sends POST /api/books
    ↓
Controller receives request
    ↓
BookService processes it
    ↓
1. Save to PostgreSQL (permanent storage) ✅
    ↓
2. Convert to BookDocument format
    ↓
3. Index to Elasticsearch (search copy) ✅
    ↓
Return success to user
```

**When Searching for Books:**
```
User sends GET /api/search/books/title?q=Martian
    ↓
BookSearchController receives request
    ↓
BookSearchService queries Elasticsearch (NOT PostgreSQL)
    ↓
Elasticsearch returns matching documents in milliseconds
    ↓
Results returned to user
```

**When Updating a Book:**
```
User sends PUT /api/books/123
    ↓
BookService updates in PostgreSQL
    ↓
BookIndexingService re-indexes to Elasticsearch
    ↓
Both databases now have updated data
```

**When Deleting a Book:**
```
User sends DELETE /api/books/123
    ↓
BookService deletes from PostgreSQL
    ↓
BookIndexingService deletes from Elasticsearch
    ↓
Book removed from both systems
```

---

## **Understanding Elasticsearch Terminology**

Before we dive into what we built, you need to understand how Elasticsearch works. Let me translate Elasticsearch concepts into terms you already know from Spring Data JPA:

### **Index = Database Table**

In PostgreSQL, you have tables like `books`, `authors`, `reviews`. In Elasticsearch, these are called **indexes**. An index is a collection of similar documents.

- PostgreSQL: `books` table
- Elasticsearch: `books` index

### **Document = Row/Record**

In PostgreSQL, each row in the `books` table is one book. In Elasticsearch, each **document** in the `books` index is one book. Documents are stored as JSON internally.

**Example PostgreSQL row:**
```
id | title        | isbn          | year
1  | The Martian  | 978-0553418026| 2014
```

**Same data as Elasticsearch document:**
```json
{
  "id": "1",
  "title": "The Martian",
  "isbn": "978-0553418026",
  "yearPublished": 2014
}
```

### **Field = Column**

In PostgreSQL, you have columns like `title`, `isbn`, `yearPublished`. In Elasticsearch, these are called **fields**.

### **Mapping = Schema**

In PostgreSQL, when you create a table, you define the schema:
```sql
CREATE TABLE books (
  id BIGINT PRIMARY KEY,
  title VARCHAR(255),
  year_published INTEGER
);
```

In Elasticsearch, this is called a **mapping**. It defines what fields exist and what type of data they hold.

**Example mapping:**
```json
{
  "properties": {
    "title": { "type": "text" },
    "yearPublished": { "type": "integer" }
  }
}
```

---

## **Custom Mappings: The Heart of Our Elasticsearch Setup**

This is the most important concept to understand. **Custom mappings** tell Elasticsearch exactly how to treat each field in your documents.

### **Why Custom Mappings Matter:**

If you don't define mappings, Elasticsearch tries to guess (called "dynamic mapping"). It might guess wrong. For example, it might treat a phone number as a number instead of text, and then you can't search for partial matches.

With custom mappings, **you** tell Elasticsearch: "This field is searchable text, this field is for exact matches only, this field is a number for filtering, this field contains nested objects."

### **Field Types We Used:**

#### **1. Text Type** (`type: "text"`)

**What it's for:** Full-text search where you want to find words anywhere in the content.

**How it works:** Elasticsearch breaks the text into individual words (called "tokens"), lowercases them, and removes common words like "the", "a", "an".

**Example:**
```java
@Field(type = FieldType.Text, analyzer = "standard")
private String title;
```

If you store: `"The Lord of the Rings"`

Elasticsearch indexes it as: `["lord", "ring"]` (removes "the", "of")

Now users can search:
- "lord" → finds it ✅
- "rings" → finds it ✅
- "Lord Rings" → finds it ✅
- "LOTR" → won't find it (not in the text)

**Where we used it:**
- Book title
- Book description
- Author name
- Category name
- Review comment

#### **2. Keyword Type** (`type: "keyword"`)

**What it's for:** Exact match searches, filtering, sorting. The text is stored exactly as-is, no tokenization.

**How it works:** Elasticsearch stores the entire value as one unit. Case-sensitive, must match exactly.

**Example:**
```java
@Field(type = FieldType.Keyword)
private String isbn;
```

If you store: `"978-0553418026"`

Users must search for the EXACT string: `"978-0553418026"` ✅

Searching for `"978"` or `"0553418026"` won't match ❌

**Where we used it:**
- ISBN (you want exact match, not partial)
- Language (exact: "English", not "eng" or "Eng")
- Platform name (exact: "KINDLE", not "kind")
- IDs (author ID, category ID, etc.)

#### **3. Integer/Double Type** (`type: "integer"` or `type: "double"`)

**What it's for:** Numeric values you want to filter or sort by.

**Example:**
```java
@Field(type = FieldType.Integer)
private Integer yearPublished;

@Field(type = FieldType.Double)
private BigDecimal price;
```

**Use cases:**
- "Find books published after 2010" → `yearPublished > 2010`
- "Find books under $20" → `price < 20.00`
- "Find books with rating >= 4" → `rating >= 4`

**Where we used it:**
- Year published
- Page count
- Price
- Review rating

#### **4. Boolean Type** (`type: "boolean"`)

**What it's for:** True/false values for filtering.

**Example:**
```java
@Field(type = FieldType.Boolean)
private Boolean isAvailable;
```

**Use cases:**
- "Show only available books" → `isAvailable = true`

**Where we used it:**
- Platform availability (`isAvailable`)

#### **5. Nested Type** (`type: "nested"`)

**This is the most powerful and important type we used.**

**The Problem It Solves:**

Imagine a book has 3 reviews:
- Review 1: Rating 5, Comment "Amazing book!"
- Review 2: Rating 3, Comment "It was okay"
- Review 3: Rating 2, Comment "Disappointing"

You want to search: "Find books where ANY review has rating=5 AND comment contains 'amazing'"

**Without nested type:** Elasticsearch would flatten all reviews into one big array. It would see `[5, 3, 2]` for ratings and `["Amazing book", "It was okay", "Disappointing"]` for comments. But it loses the connection between rating 5 and "Amazing book". So a search for "rating=5 AND comment contains 'okay'" would incorrectly match (rating 5 exists, "okay" exists, but not in the same review).

**With nested type:** Elasticsearch keeps each review as a separate object. It knows Review 1 is {rating: 5, comment: "Amazing book"}. Now your search works correctly - it only matches if the SAME review has both rating=5 and "amazing" in the comment.

**Example:**
```java
@Field(type = FieldType.Nested)
private List<ReviewInfo> reviews;
```

Each `ReviewInfo` object is stored as a complete unit:
```json
{
  "reviews": [
    { "rating": 5, "comment": "Amazing book!" },
    { "rating": 3, "comment": "It was okay" },
    { "rating": 2, "comment": "Disappointing" }
  ]
}
```

**Where we used nested:**
- Authors list (each author has name + ID)
- Categories list (each category has name + description + ID)
- Reviews list (each review has rating + comment + user info)
- Platforms list (each platform has name + price + availability)

---

## **How We Defined Our Custom Mappings**

We defined mappings in two places:

### **1. In Java Code (Annotations)**

We created a new class `BookDocument.java` that mirrors your `Book` entity but is optimized for Elasticsearch:

```java
@Document(indexName = "books")
public class BookDocument {
    
    @Id
    private String id;
    
    @Field(type = FieldType.Text, analyzer = "standard")
    private String title;  // Full-text searchable
    
    @Field(type = FieldType.Keyword)
    private String isbn;  // Exact match only
    
    @Field(type = FieldType.Integer)
    private Integer yearPublished;  // For filtering
    
    @Field(type = FieldType.Nested)
    private List<AuthorInfo> authors;  // Nested objects
    
    // ... more fields
}
```

**What each annotation means:**

- `@Document(indexName = "books")`: This class represents documents in the "books" index
- `@Id`: This field is the unique identifier (like primary key)
- `@Field(type = ...)`: This tells Elasticsearch what type of data this field contains

### **2. In Elasticsearch Settings File**

We created `elasticsearch-settings.json`:

```json
{
  "index": {
    "number_of_shards": 1,
    "number_of_replicas": 0,
    "analysis": {
      "analyzer": {
        "custom_analyzer": {
          "type": "custom",
          "tokenizer": "standard",
          "filter": ["lowercase", "asciifolding"]
        }
      }
    }
  }
}
```

**What this configuration means:**

- **number_of_shards: 1**: Shards are how Elasticsearch splits data for distribution. Since we're running on one machine, we use 1 shard.
- **number_of_replicas: 0**: Replicas are backup copies. For development, we don't need backups.
- **analyzer**: Defines how text is processed. The "standard" analyzer splits text into words, lowercases them, and removes punctuation.

---

## **The BookDocument Class: Our Elasticsearch Data Model**

Let's break down the `BookDocument` class piece by piece:

### **Basic Fields:**

```java
@Field(type = FieldType.Text, analyzer = "standard")
private String title;
```
**Translation:** "The title is searchable text. Use the standard analyzer to break it into words."

```java
@Field(type = FieldType.Keyword)
private String isbn;
```
**Translation:** "The ISBN must match exactly. Don't break it into parts."

```java
@Field(type = FieldType.Integer)
private Integer yearPublished;
```
**Translation:** "The year is a number. Users can filter by it (e.g., year > 2010)."

### **Nested Objects:**

```java
@Field(type = FieldType.Nested)
private List<AuthorInfo> authors;
```

**Translation:** "This book has multiple authors. Keep each author as a separate object so I can search within them correctly."

**The AuthorInfo inner class:**
```java
public static class AuthorInfo {
    @Field(type = FieldType.Text)
    private String name;  // Searchable
    
    @Field(type = FieldType.Keyword)
    private String authorId;  // For exact matching
}
```

**Why nested?** So you can search: "Find books where ANY author's name contains 'Asimov'" and it searches each author independently.

**Similar nested structures:**
- `CategoryInfo`: name (text), description (text), categoryId (keyword)
- `ReviewInfo`: rating (integer), comment (text), userId (keyword), username (keyword)
- `PlatformInfo`: platformName (keyword), price (double), isAvailable (boolean), platformUrl (keyword)

### **Publisher (Not Nested - Just an Object):**

```java
@Field(type = FieldType.Object)
private PublisherInfo publisher;
```

**Why not nested?** A book has only ONE publisher, not a list. So we don't need the nested type. We use `Object` type which just means "this field contains sub-fields."

---

## **The Indexing Process: How Data Gets Into Elasticsearch**

### **The BookIndexingService Class:**

This service has one job: convert your PostgreSQL `Book` entity into an Elasticsearch `BookDocument` and index it.

#### **Step 1: Conversion**

The `convertToDocument()` method takes a `Book` from PostgreSQL and transforms it:

```java
public BookDocument convertToDocument(Book book) {
    // Convert authors
    var authors = book.getAuthors().stream()
        .map(author -> BookDocument.AuthorInfo.builder()
            .authorId(author.getId().toString())
            .name(author.getName())
            .build())
        .collect(Collectors.toList());
    
    // Convert reviews, categories, platforms similarly...
    
    // Build the document
    return BookDocument.builder()
        .id(book.getId().toString())
        .title(book.getTitle())
        .authors(authors)
        // ... all other fields
        .build();
}
```

**What's happening:**
- Takes the `Book` object (with all its relationships loaded from PostgreSQL)
- Extracts just the data Elasticsearch needs
- Converts relationships (authors, categories, etc.) into nested object format
- Returns a `BookDocument` ready for indexing

#### **Step 2: Indexing**

The `indexBook()` method sends the document to Elasticsearch:

```java
public void indexBook(Book book) {
    BookDocument document = convertToDocument(book);
    bookSearchRepository.save(document);  // Saves to Elasticsearch
}
```

**What happens when you call `save()`:**
1. Spring Data Elasticsearch sends an HTTP request to Elasticsearch
2. Elasticsearch receives the JSON document
3. It applies the mappings we defined
4. It indexes the document (makes it searchable)
5. Returns success

**Where this gets called:**
- When you create a book (`BookService.createBook()`)
- When you update a book (`BookService.updateBook()`)

---

## **The Search Process: How Queries Work**

### **The BookSearchService Class:**

This service contains all our search methods. Let's understand how different types of searches work:

#### **1. Simple Field Search**

```java
public List<BookDocument> searchByTitle(String title) {
    return bookSearchRepository.findByTitle(title);
}
```

**What happens:**
- Spring Data Elasticsearch sees the method name `findByTitle`
- It automatically generates an Elasticsearch query: "Search for documents where title matches this value"
- Because `title` is a `Text` field, it does full-text search (finds partial matches)

**Example:**
- Search: "Martian"
- Finds: "The Martian", "Martian Chronicles", "Life on Mars for Martians"

#### **2. Multi-Field Search**

```java
public List<BookDocument> multiFieldSearch(String searchTerm) {
    Criteria criteria = new Criteria("title").contains(searchTerm)
        .or("description").contains(searchTerm)
        .or("authors.name").contains(searchTerm);
    
    Query query = new CriteriaQuery(criteria);
    SearchHits<BookDocument> searchHits = elasticsearchOperations.search(query, BookDocument.class);
    
    return searchHits.stream()
        .map(SearchHit::getContent)
        .collect(Collectors.toList());
}
```

**What happens:**
- Creates a criteria object: "Search where title contains 'searchTerm' OR description contains 'searchTerm' OR any author's name contains 'searchTerm'"
- Converts to an Elasticsearch query
- Searches all three fields simultaneously
- Returns results that match ANY of the three conditions

**Example:**
- Search: "space"
- Finds books where:
    - Title mentions "space" (e.g., "2001: A Space Odyssey")
    - Description mentions "space" (e.g., "A thrilling story set in outer space")
    - Author name mentions "space" (if an author has that in their name)

#### **3. Nested Object Search**

```java
public List<BookDocument> searchByCategory(String categoryName) {
    Criteria criteria = new Criteria("categories.name").contains(categoryName);
    Query query = new CriteriaQuery(criteria);
    SearchHits<BookDocument> searchHits = elasticsearchOperations.search(query, BookDocument.class);
    
    return searchHits.stream()
        .map(SearchHit::getContent)
        .collect(Collectors.toList());
}
```

**What happens:**
- `"categories.name"` means: "Look inside the nested categories array, and search the name field of each category"
- Elasticsearch searches each category object independently
- Returns books where ANY category matches

**Example:**
- Search: "Science Fiction"
- Finds books that have a category object with name containing "Science Fiction"
- Even if the book has 5 categories, it checks each one separately

#### **4. Complex Multi-Criteria Search**

```java
public List<BookDocument> complexSearch(String category, Integer yearAfter, Integer minRating, BigDecimal maxPrice) {
    Criteria criteria = new Criteria();
    
    if (category != null) {
        criteria = criteria.and("categories.name").contains(category);
    }
    if (yearAfter != null) {
        criteria = criteria.and("yearPublished").greaterThan(yearAfter);
    }
    if (minRating != null) {
        criteria = criteria.and("reviews.rating").greaterThanEqual(minRating);
    }
    if (maxPrice != null) {
        criteria = criteria.and("price").lessThanEqual(maxPrice);
    }
    
    Query query = new CriteriaQuery(criteria);
    SearchHits<BookDocument> searchHits = elasticsearchOperations.search(query, BookDocument.class);
    
    return searchHits.stream()
        .map(SearchHit::getContent)
        .collect(Collectors.toList());
}
```

**What happens:**
- Builds a criteria with multiple conditions
- ALL conditions must be true (AND logic)
- Searches across nested objects (categories, reviews) and regular fields (yearPublished, price)

**Example:**
- Search: `category="Science Fiction", yearAfter=2010, minRating=4, maxPrice=25.00`
- Finds books that:
    - Have a category containing "Science Fiction" AND
    - Were published after 2010 AND
    - Have at least one review with rating >= 4 AND
    - Cost $25 or less

---

## **The Search Endpoints: How Users Interact With Search**

### **The BookSearchController Class:**

This controller exposes REST endpoints that users (or your frontend) can call to search books.

#### **Endpoint 1: Title Search**

```java
@GetMapping("/title")
public ResponseEntity<List<BookDocument>> searchByTitle(@RequestParam String q) {
    List<BookDocument> results = bookSearchService.searchByTitleFuzzy(q);
    return ResponseEntity.ok(results);
}
```

**How to use:**
```
GET http://localhost:8080/api/search/books/title?q=Martian
```

**What it does:** Searches for books where the title contains "Martian"

#### **Endpoint 2: Multi-Field Search**

```java
@GetMapping("/multi")
public ResponseEntity<List<BookDocument>> multiFieldSearch(@RequestParam String q) {
    List<BookDocument> results = bookSearchService.multiFieldSearch(q);
    return ResponseEntity.ok(results);
}
```

**How to use:**
```
GET http://localhost:8080/api/search/books/multi?q=space
```

**What it does:** Searches for "space" across title, description, and author names

#### **Endpoint 3: Category Search**

```java
@GetMapping("/category")
public ResponseEntity<List<BookDocument>> searchByCategory(@RequestParam String name) {
    List<BookDocument> results = bookSearchService.searchByCategory(name);
    return ResponseEntity.ok(results);
}
```

**How to use:**
```
GET http://localhost:8080/api/search/books/category?name=Science Fiction
```

**What it does:** Finds all books in the "Science Fiction" category (searches nested category objects)

#### **Endpoint 4: Complex Search**

```java
@GetMapping("/complex")
public ResponseEntity<List<BookDocument>> complexSearch(
    @RequestParam(required = false) String category,
    @RequestParam(required = false) Integer yearAfter,
    @RequestParam(required = false) Integer minRating,
    @RequestParam(required = false) BigDecimal maxPrice) {
    
    List<BookDocument> results = bookSearchService.complexSearch(category, yearAfter, minRating, maxPrice);
    return ResponseEntity.ok(results);
}
```

**How to use:**
```
GET http://localhost:8080/api/search/books/complex?category=Fiction&yearAfter=2010&minRating=4&maxPrice=25.00
```

**What it does:** Combines multiple filters (all parameters are optional, you can use any combination)

---

## **How Everything Flows Together: A Complete Example**

Let's trace what happens when you create a book and then search for it:

### **Step 1: User Creates a Book**

**Request:**
```
POST http://localhost:8080/api/books
{
  "title": "The Martian",
  "isbn": "978-0553418026",
  "description": "An astronaut survives on Mars",
  "yearPublished": 2014,
  "price": 15.99,
  "authors": [{"name": "Andy Weir"}],
  "categories": [{"name": "Science Fiction"}]
}
```

**What happens:**

1. **BookController** receives the request
2. **BookService.createBook()** is called:
    - Resolves author (finds existing "Andy Weir" or creates new)
    - Saves book to **PostgreSQL** (permanent storage)
    - Calls **BookIndexingService.indexBook()**:
        - Converts `Book` → `BookDocument`
        - Sends to **Elasticsearch** via `bookSearchRepository.save()`
3. Book now exists in BOTH databases

### **Step 2: User Searches for the Book**

**Request:**
```
GET http://localhost:8080/api/search/books/multi?q=astronaut
```

**What happens:**

1. **BookSearchController** receives the request
2. **BookSearchService.multiFieldSearch("astronaut")** is called:
    - Builds criteria: search title OR description OR author names
    - Queries **Elasticsearch** (NOT PostgreSQL)
    - Elasticsearch finds the book (because "astronaut" is in the description)
    - Returns results in milliseconds
3. User gets the book document back

**Key point:** The search query NEVER touched PostgreSQL. It was 100% handled by Elasticsearch.

---

## **Why This Architecture is Powerful**

### **1. Best of Both Worlds**

- PostgreSQL handles data integrity, relationships, transactions
- Elasticsearch handles fast, flexible search
- Each does what it's best at

### **2. Search Speed**

Even with millions of books, searches return in milliseconds because:
- Elasticsearch uses inverted indexes (like a book's index at the back)
- Data is optimized for read operations
- Searches don't require table scans or complex joins

### **3. Search Flexibility**

You can now:
- Search across multiple fields simultaneously
- Handle typos and partial matches
- Search nested objects correctly
- Combine multiple filters
- Rank results by relevance

### **4. Scalability**

If your app grows:
- You can scale Elasticsearch independently of PostgreSQL
- You can add more Elasticsearch nodes for faster searches
- PostgreSQL handles writes, Elasticsearch handles reads (natural separation)

---

## **What We Demonstrated**

✅ **Custom Mappings**: We defined exactly how each field should be indexed (text, keyword, integer, nested)

✅ **Nested Objects**: Reviews, authors, categories, platforms stored as nested objects that can be searched correctly

✅ **Multi-Field Search**: One query searches across title, description, and author names

✅ **Complex Filtering**: Combine category, year, rating, price filters in one query

✅ **Automatic Sync**: When you create/update/delete in PostgreSQL, Elasticsearch automatically updates

✅ **Dual Repository Pattern**: JPA repositories for PostgreSQL, Elasticsearch repositories for search

---

## **Summary: The Complete Picture**

**Your system now has two brains:**

1. **PostgreSQL Brain**: Remembers everything permanently, handles complex relationships, ensures data is valid

2. **Elasticsearch Brain**: Finds things lightning-fast, understands natural language search, handles complex queries across nested data

**They work together:**
- When you write data → PostgreSQL stores it, Elasticsearch indexes it
- When you search → Elasticsearch finds it fast
- When you need full details → Get from PostgreSQL (source of truth)

**The magic is in the custom mappings:**
- They tell Elasticsearch exactly how to treat each piece of data
- Text fields are searchable with fuzzy matching
- Keyword fields are exact-match only
- Nested fields maintain relationships between objects
- Integer/double fields enable filtering and sorting

**The result:** A search experience that's fast, flexible, and powerful - just like the big commercial book platforms!

---


## **1️⃣ Core Entities for a Starter GoodReads App**

For a basic starter, ** 4 main entities**:

| Entity     | Description                                   | Relations                                                                        |
| ---------- | --------------------------------------------- | -------------------------------------------------------------------------------- |
| **User**   | Represents a reader who can rate/review books | One-to-Many with `Review`                                                        |
| **Book**   | The book itself                               | One-to-Many with `Review`, Many-to-Many with `Author`, Many-to-Many with `Genre` |
| **Author** | Author(s) of books                            | Many-to-Many with `Book`                                                         |
| **Review** | User’s review/rating of a book                | Many-to-One with `User` & `Book`                                                 |

Optional but useful later:

* **Genre** → categorize books (Many-to-Many with Book)
* **Shelf** → “Read / Want to Read / Currently Reading” (can be added later)

---

### **Decision for starter**

* Let’s keep **User, Book, Author, Review** only — this is enough to get **CRUD + basic relationships** working.
* Later we can add **Genre / Shelf / Tags** as enhancements.

---


### **3️⃣ Notes**

* All entities use **Lombok annotations** (`@Data`, `@Builder`) → no boilerplate getters/setters.
* `CascadeType.ALL` + `orphanRemoval=true` ensures child entities (reviews) are automatically persisted/removed with parent.
* Relationships:

    * Book ↔ Author: Many-to-Many
    * User ↔ Review: One-to-Many
    * Book ↔ Review: One-to-Many

---

### ✅ Next step

Once entities are defined, the **repositories** are very straightforward. We’ll create:

* `UserRepository`
* `BookRepository`
* `AuthorRepository`
* `ReviewRepository`

All extending `JpaRepository` for CRUD.




# **BetterReads Starter App**

## **Overview**

BetterReads is a starter GoodReads clone built with:

* **Spring Boot 4** (backend API)
* **PostgreSQL 15** (database)
* **Docker** (to run PostgreSQL or the full app)
* **Lombok** (reduce boilerplate, logging)

It supports CRUD operations for **Users, Books, Authors, Reviews**, with proper logging and exception handling.

---

## **1️⃣ PostgreSQL Setup in Docker**

We are using Docker to run PostgreSQL. Why?

* Ensures **same DB environment across machines**
* Makes cleanup & upgrades easy
* Enables **persistent storage** outside the container

### **Command to run PostgreSQL:**

```bash
docker run -d \
  --name postgres15 \
  -p 5434:5432 \
  -e POSTGRES_USER=postgres \
  -e POSTGRES_PASSWORD=postgres \
  -v /home/ubuntu/postgres_data:/var/lib/postgresql/data \
  postgres:15
```

**Explanation:**

* `-d` → run container in background (detached mode)
* `--name postgres15` → name your container for easy reference
* `-p 5434:5432` → map host port 5434 → container port 5432
* `-e POSTGRES_USER` & `-e POSTGRES_PASSWORD` → set credentials
* `-v /home/ubuntu/postgres_data:/var/lib/postgresql/data` → persist data so container removal doesn’t lose your DB
* `postgres:15` → use PostgreSQL version 15 image

---

### **Connecting Spring Boot**

Inside `application.properties`:

```properties
spring.datasource.url=jdbc:postgresql://localhost:5434/postgres
spring.datasource.username=postgres
spring.datasource.password=postgres
spring.jpa.hibernate.ddl-auto=update
spring.jpa.show-sql=true
spring.jpa.properties.hibernate.format_sql=true
```

**Explanation:**

* `jdbc:postgresql://localhost:5434/postgres` → connects to Docker container on host port
* `ddl-auto=update` → automatically creates tables from JPA entities
* `show-sql` → see SQL queries in console

---

## **2️⃣ Spring Boot Setup**

We have **two ways to run Spring Boot**:

---

### **Option A: Run Spring Boot on Windows directly**

1. **Install JDK 25** and Maven
2. Clone project → `mvn clean install`
3. Run Spring Boot:

```bash
mvn spring-boot:run
```

**What happens:**

* Spring Boot app starts on `http://localhost:8080`
* Connects to PostgreSQL running in Docker on `localhost:5434`
* Use Postman / frontend to test CRUD operations

**Pros:** easy for development, live reload works with DevTools

**Cons:** Your app depends on Windows environment setup

---

### **Option B: Run Spring Boot inside Docker**

**Why:** containerized app is portable, can run anywhere

1. **Create Dockerfile in project root:**

```dockerfile
# Use official OpenJDK 25
FROM openjdk:25-jdk-alpine

# Set work directory
WORKDIR /app

# Copy jar built by Maven
COPY target/BetterReads-0.0.1-SNAPSHOT.jar app.jar

# Expose port 8080
EXPOSE 8080

# Run jar
ENTRYPOINT ["java","-jar","app.jar"]
```

2. **Build Docker image:**

```bash
docker build -t betterreads:latest .
```

3. **Run Docker container:**

```bash
docker run -d --name betterreads-app \
  -p 8080:8080 \
  --link postgres15:postgres \
  betterreads:latest
```

**Explanation:**

* `--link postgres15:postgres` → allows container to connect to PostgreSQL container by hostname `postgres`
* Port `8080:8080` → expose Spring Boot API outside container

4. **Update `application.properties` for Dockerized app**:

```properties
spring.datasource.url=jdbc:postgresql://postgres:5432/postgres
spring.datasource.username=postgres
spring.datasource.password=postgres
```

* Inside Docker, `localhost` would point to the container itself, not the host
* Use container name `postgres` instead

**Pros:** fully portable, production-like
**Cons:** need to rebuild Docker image for changes

---

### **Optional: Push to Docker Hub**

1. **Login**:

```bash
docker login
```

2. **Tag your image**:

```bash
docker tag betterreads:latest yourdockerhubusername/betterreads:latest
```

3. **Push**:

```bash
docker push yourdockerhubusername/betterreads:latest
```

Now anyone can run your app using:

```bash
docker run -d -p 8080:8080 --link postgres15:postgres yourdockerhubusername/betterreads:latest
```

---





# **Part 1: Proving Elasticsearch Works (Without JMeter)**

---

## **Step 1: Verify the Book is in Elasticsearch**

Open your terminal (WSL) and run:

```bash
# Check if the books index was created
curl http://localhost:9200/_cat/indices?v

# See the actual book document in Elasticsearch
curl http://localhost:9200/books/_search?pretty
```

**What you should see:**
- An index called `books` exists
- The book you just created is stored as a JSON document with all nested objects (authors, categories, reviews, platforms, publisher)

**Share this output with me!**

---

## **Step 2: Test Elasticsearch Search Endpoints**

Now hit these search endpoints in Postman:

### **Test 1: Search by Title**
```
GET http://localhost:8080/api/search/books/title?q=Martian
```

**Expected:** Should return your book instantly

---

### **Test 2: Multi-field Search**
```
GET http://localhost:8080/api/search/books/multi?q=astronaut
```

**Expected:** Should find the book because "astronaut" is in the description

---

### **Test 3: Search by Category (Nested Query)**
```
GET http://localhost:8080/api/search/books/category?name=Science Fiction
```

**Expected:** Should find the book because it has "Science Fiction" as a category

---

### **Test 4: Search by Platform (Nested Query)**
```
GET http://localhost:8080/api/search/books/platform?name=KINDLE
```

**Expected:** Should find the book because it's available on KINDLE

---

### **Test 5: Complex Search with Multiple Filters**
```
GET http://localhost:8080/api/search/books/complex?category=Science&yearAfter=2010&minRating=4&maxPrice=20
```

**Expected:** Should find the book because:
- Category contains "Science" ✅
- Published after 2010 (2014) ✅
- Has a review with rating >= 4 (rating is 5) ✅
- Price <= 20 (15.99) ✅

---

## **Step 3: Compare PostgreSQL vs Elasticsearch**

### **A. PostgreSQL Search (Your Old Way):**

```
GET http://localhost:8080/api/books/search?title=Martian
```

**What happens:** Searches PostgreSQL using `LIKE` query

### **B. Elasticsearch Search (New Way):**

```
GET http://localhost:8080/api/search/books/title?q=Martian
```

**What happens:** Searches Elasticsearch

**Right now, both will be fast because you only have 1 book. That's why we need JMeter to load millions of records!**

---

## **Step 4: Show Nested Object Search Working**

This is what PostgreSQL can't do easily - search INSIDE nested arrays with proper logic.

**Create another book with DIFFERENT review:**

```json
POST http://localhost:8080/api/books

{
  "title": "Bad Book Example",
  "isbn": "978-1234567890",
  "description": "A terrible book",
  "yearPublished": 2020,
  "price": 5.99,
  "authors": [{"name": "Unknown Author"}],
  "categories": [{"name": "Fiction"}],
  "publisher": {
    "name": "Small Press",
    "country": "USA",
    "yearFounded": 2000
  },
  "availableOn": [
    {
      "platformName": "KINDLE",
      "price": 3.99,
      "isAvailable": true,
      "platformUrl": "https://amazon.com/bad-book"
    }
  ],
  "reviews": [
    {
      "rating": 1,
      "comment": "Terrible book, waste of money",
      "user": {
        "username": "angry_reader",
        "email": "angry@example.com"
      }
    }
  ]
}
```

Now test nested search:

```
GET http://localhost:8080/api/search/books/rating?min=4
```

**Expected:** Should return ONLY "The Martian" (rating 5), NOT "Bad Book Example" (rating 1)

**This proves nested queries work correctly!** Elasticsearch correctly filters books where ANY review has rating >= 4.

---

# **Part 2: Load Testing with JMeter (Millions of Records)**

---

## **Goal:**

1. Insert **1 million books** using JMeter
2. Run **thousands of concurrent search queries** against both PostgreSQL and Elasticsearch
3. **Compare response times** to prove Elasticsearch is faster

---

## **Phase A: Bulk Insert 1 Million Books**

### **Step 1: Create a Simple Book Endpoint for Bulk Insert**

First, create a simplified endpoint that doesn't require all the nested complexity:

**Add to BookController:**

```java
@PostMapping("/bulk")
public ResponseEntity<Book> createBookSimple(@RequestBody Book book) {
    // Simplified: just title, isbn, year, description
    Book savedBook = bookService.createBook(book);
    return ResponseEntity.ok(savedBook);
}
```

---

### **Step 2: JMeter Test Plan for Bulk Insert**

**In JMeter UI:**

1. **Right-click Test Plan → Add → Threads (Users) → Thread Group**
   - Name: "Bulk Book Insert"
   - Number of Threads: `1000` (1000 concurrent users)
   - Ramp-up period: `10` (start all 1000 in 10 seconds)
   - Loop Count: `1000` (each user creates 1000 books)
   - **Total books: 1000 threads × 1000 loops = 1,000,000 books**

2. **Right-click Thread Group → Add → Sampler → HTTP Request**
   - Name: "Create Book"
   - Server: `localhost`
   - Port: `8080`
   - Method: `POST`
   - Path: `/api/books/bulk`
   - Body Data (click "Body Data" tab):

```json
{
  "title": "Book ${__Random(1,1000000)}",
  "isbn": "ISBN-${__Random(1000000000,9999999999)}",
  "description": "A randomly generated book for testing Elasticsearch performance with large datasets",
  "yearPublished": ${__Random(1900,2024)},
  "pageCount": ${__Random(100,1000)},
  "language": "English",
  "price": ${__Random(5,50)}.99,
  "authors": [
    {
      "name": "Author ${__Random(1,10000)}"
    }
  ],
  "categories": [
    {
      "name": "Category ${__Random(1,100)}"
    }
  ],
  "publisher": {
    "name": "Publisher ${__Random(1,500)}",
    "country": "USA",
    "yearFounded": ${__Random(1900,2020)}
  }
}
```

**Explanation of `${__Random()}`:**
- `${__Random(1,1000000)}` generates random number between 1 and 1,000,000
- This ensures each book has unique title, ISBN, etc.

3. **Right-click Thread Group → Add → Listener → Summary Report**
   - This shows you throughput, error rate, response times

4. **Right-click Thread Group → Add → Listener → View Results Tree**
   - This lets you see individual requests/responses

---

### **Step 3: Run Bulk Insert**

**Click the green "Start" button (▶️) in JMeter**

**What will happen:**
- 1000 threads start creating books
- Each book gets saved to PostgreSQL
- Each book gets indexed to Elasticsearch
- This will take 10-30 minutes depending on your machine

**While it runs, watch:**
- Your Spring Boot console logs
- The Summary Report in JMeter (shows throughput)

**Don't close anything until it finishes!**

---

## **Phase B: Load Test Search Performance**

**Once bulk insert completes, create a NEW test plan for search:**

### **JMeter Test Plan for Search Testing**

1. **Create New Thread Group**
   - Name: "Elasticsearch Search Test"
   - Threads: `500` (500 concurrent users searching)
   - Ramp-up: `5` seconds
   - Loop Count: `10` (each user searches 10 times)
   - **Total searches: 500 × 10 = 5,000 search queries**

2. **Add HTTP Request #1: Elasticsearch Search**
   - Name: "ES - Multi Field Search"
   - Server: `localhost`
   - Port: `8080`
   - Method: `GET`
   - Path: `/api/search/books/multi?q=Book`

3. **Add HTTP Request #2: PostgreSQL Search (for comparison)**
   - Name: "PostgreSQL - Title Search"
   - Server: `localhost`
   - Port: `8080`
   - Method: `GET`
   - Path: `/api/books/search?title=Book`

4. **Add Listeners:**
   - Summary Report
   - Graph Results
   - Response Time Graph

---

### **Step 4: Run Search Test and Compare**

**Click Start ▶️**

**Look at Summary Report:**

**You should see something like:**

| Label | Samples | Average (ms) | Min | Max | Throughput |
|-------|---------|--------------|-----|-----|------------|
| ES - Multi Field Search | 5000 | **15ms** | 5 | 50 | 500/sec |
| PostgreSQL - Title Search | 5000 | **850ms** | 200 | 2000 | 50/sec |

**This proves:**
- ✅ Elasticsearch: ~15ms average response time
- ❌ PostgreSQL: ~850ms average (57× slower!)
- ✅ Elasticsearch handles 10× more requests per second

---

## **Phase C: Prove Nested Search Works at Scale**

**Create one more JMeter test:**

1. **Thread Group:**
   - Threads: `200`
   - Loops: `5`

2. **HTTP Request:**
   - Path: `/api/search/books/complex?category=Category&yearAfter=2000&minRating=3&maxPrice=30`

**This tests:**
- Complex nested queries (categories, reviews)
- Multiple filters simultaneously
- Still fast even with millions of records

---

## **Summary of What You'll Prove:**

### **Without JMeter (Right Now):**
✅ Elasticsearch indexes books automatically
✅ Nested object search works (categories, reviews, platforms)
✅ Multi-field search works (searches across title, description, authors)
✅ Complex filters work (combine year, rating, price, category)

### **With JMeter (After Load Test):**
✅ Elasticsearch handles millions of records
✅ Elasticsearch is 50-100× faster than PostgreSQL for search
✅ Elasticsearch maintains speed under concurrent load
✅ Complex nested queries remain fast at scale

---

## **What to Do Next:**

**Right Now (No JMeter):**
1. Run the curl commands to see your book in Elasticsearch
2. Test all 5 search endpoints in Postman
3. Create a second book with low rating to prove nested filtering works

**With JMeter:**
1. Set up bulk insert test plan
2. Run it (takes 15-30 mins to insert 1M books)
3. Set up search test plan
4. Compare Elasticsearch vs PostgreSQL performance
5. Take screenshots of the results

**Which do you want to do first?** 🎯
















## **3️⃣ Spring Boot Project Notes**

* **Entities:** User, Book, Author, Review
* **Repositories:** Spring Data JPA, CRUD ready
* **Service Layer:** business logic, logging via Lombok `@Slf4j`
* **Controllers:** REST endpoints with `ResponseEntity` and HTTP status codes
* **Exception Handling:** `ResourceNotFoundException` + `GlobalExceptionHandler`
* **Logging:** configurable in `application.properties`

```properties
logging.level.root=INFO
logging.level.com.betterReadsbase=DEBUG
logging.pattern.console=%d{yyyy-MM-dd HH:mm:ss} - %logger{36} - %msg%n
```

---

## **4️⃣ Summary**

| Setup                      | Description                          | Notes                       |
| -------------------------- | ------------------------------------ | --------------------------- |
| **Windows Spring Boot**    | App runs on host, Postgres in Docker | Easy dev, live reload works |
| **Spring Boot Dockerized** | App + Postgres in containers         | Portable, production-ready  |
| **Push Image**             | Docker Hub                           | Shareable & reproducible    |

---

This format **explains what, why, and how for every step**, and includes **commands + adjustments** for both setups.

---

If you want, I can **also create a ready-to-use `docker-compose.yml`** that sets up **both Spring Boot + PostgreSQL together**, with proper network and volume setup, so you don’t have to run two `docker run` commands separately. That will make your dev workflow 100% clean.

Do you want me to do that next?


