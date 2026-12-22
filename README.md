# I-Wish

I-Wish is a wish list app. You add things you wish for, your friends see your list
and chip in money for an item, and when an item reaches 100% it is bought for you.
Friends can also plan a gift together in a secret group chat that the gift owner can't see.

The project has two parts:

| Repo | What it is |
|---|---|
| [iWish_server](https://github.com/abdulsalam0mohamed-dot/iWish_server) | JavaFX server window + socket server (port 5000) + Derby database |
| [iWish_client](https://github.com/abdulsalam0mohamed-dot/iWish_client) | JavaFX app that every user runs |

## What you need

- JDK 11 or newer (we use JDK 17)
- Apache NetBeans (or Maven on the command line)
- Java DB / Apache Derby (comes with NetBeans, or download Derby 10.x)

## 1. Set up the database

1. Start Java DB: in NetBeans open **Services → Databases**, right-click **Java DB → Start Server** (it runs on port 1527).
2. Right-click **Java DB → Create Database**:
   - Database name: `iWish`
   - User name: `root`
   - Password: `root`
3. Connect to `jdbc:derby://localhost:1527/iWish`, right-click it → **Execute Command**, and run:

```sql
CREATE TABLE USERS (ID INT GENERATED ALWAYS AS IDENTITY PRIMARY KEY, USERNAME VARCHAR(100) UNIQUE, EMAIL VARCHAR(200),
  PASSWORDHASH VARCHAR(200), NAME VARCHAR(200), BIRTHDAY DATE, AVATARPATH VARCHAR(300));
CREATE TABLE FRIEND_REQUESTS (ID INT GENERATED ALWAYS AS IDENTITY PRIMARY KEY, SENDER_ID INT, RECEIVER_ID INT, STATUS VARCHAR(20));
CREATE TABLE FRIENDSHIPS (ID INT GENERATED ALWAYS AS IDENTITY PRIMARY KEY, USER_A_ID INT, USER_B_ID INT);
CREATE TABLE ITEMS (ID INT GENERATED ALWAYS AS IDENTITY PRIMARY KEY, NAME VARCHAR(200), PRICE DOUBLE,
  CATEGORY VARCHAR(100), NOTE VARCHAR(500), IS_VISIBLE SMALLINT DEFAULT 1);
CREATE TABLE WISH_LISTS (ID INT GENERATED ALWAYS AS IDENTITY PRIMARY KEY, OWNER_ID INT, TITLE VARCHAR(200));
CREATE TABLE WISH_LIST_ITEMS (ID INT GENERATED ALWAYS AS IDENTITY PRIMARY KEY, WISHLIST_ID INT, ITEM_ID INT,
  TARGETAMOUNT DOUBLE, COLLECTEDAMOUNT DOUBLE, ISCOMPLETED BOOLEAN);
CREATE TABLE CONTRIBUTIONS (ID INT GENERATED ALWAYS AS IDENTITY PRIMARY KEY, WISHITEM_ID INT, CONTRIBUTOR_ID INT, AMOUNT DOUBLE);
CREATE TABLE GIFT_GROUPS (ID INT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  OWNER_ID INT NOT NULL, CREATOR_ID INT NOT NULL, GIFT_NAME VARCHAR(200), GROUP_NAME VARCHAR(200));
CREATE TABLE GIFT_GROUP_MEMBERS (GROUP_ID INT NOT NULL, USER_ID INT NOT NULL,
  PRIMARY KEY (GROUP_ID, USER_ID));
CREATE TABLE NOTIFICATIONS (ID INT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  USER_ID INT NOT NULL, LINE VARCHAR(1000) NOT NULL, IS_READ BOOLEAN DEFAULT FALSE,
  CREATED_AT TIMESTAMP DEFAULT CURRENT_TIMESTAMP);
```

The server doesn't create any tables, so run all of these before you start it.

If your database already has an `ITEMS` table without the new columns, add them:

```sql
ALTER TABLE ITEMS ADD COLUMN CATEGORY VARCHAR(100);
ALTER TABLE ITEMS ADD COLUMN NOTE VARCHAR(500);
ALTER TABLE ITEMS ADD COLUMN IS_VISIBLE SMALLINT DEFAULT 1;
```

## 2. Run the server

1. Open `iWish_server` in NetBeans.
2. Make sure Java DB is running (step 1).
3. Press **Run** (or `mvn clean javafx:run` in the project folder).

The server window opens and the output shows `Database Connected Successfully!` and
`Server started on port 5000`. Leave it running. From the window you can stop the server
and add items to the items catalog.

The database settings are at the top of `Server.java` (`DB_URL`, `USER`, `PASS`, `PORT`) if yours are different.

## 3. Run the client

1. Find the IP address of the PC running the server (`ipconfig` on Windows, look for IPv4 Address).
2. Open `iWish_client` and put that IP in `ClientConnection.java`:

   ```java
   private static final String SERVER_IP = "192.168.1.22";
   ```

   If the server and the client are on the same PC you can use `"127.0.0.1"`.
   All PCs must be on the same network, and Windows Firewall must allow Java on port 5000.
3. Press **Run** (or `mvn clean javafx:run`).

To try chats and gifts on one PC, run the client two or three times and sign in as different users.

## 4. Using the app

**Sign up / sign in**
Make an account with a username, email, name, birthday and password, then sign in.

**Friends and requests**
- *Friends* shows your friends. Press *Add a friend*, search by name or email, and send a friend request.
- *Requests* shows requests you got (Accept / Decline) and requests you sent.
  The number next to *Requests* in the sidebar is how many are waiting.
- Open a friend to see their wish list, remove a friend, or send them a message.

**My Wish List**
- *Add item*: write the item name, price and category, add a photo and a note for your friends if you want, then *Save item*.
- Untick *Let friends see this item* if you don't want friends to see it yet.
- Each item shows how much has been collected so far.

**Chipping in**
Open a friend's wish list, choose an item and enter how much you want to add (at least E£100).
When the total reaches 100% the item is complete:
- the owner gets a "your wish was bought" notification and a celebration video plays for them
  (on any screen, it opens Notifications by itself),
- everyone who chipped in gets a "gift bought" notification.

**Chats**
- Chat with any friend. The number next to *Chats* in the sidebar is how many new messages you haven't read.
- Messages are sent live and are **not saved**: the other person only gets them if they are online,
  and the chat starts empty when you sign in again.

**Secret gift groups**
In *Chats* press *New gift group*, choose the friend and the wish item, tick the friends to invite,
and create it. Everyone in the group can plan the gift together. The gift owner is never a member,
doesn't see the group, and can't open it. The group is saved, so people who were offline find it
when they sign in.

**Notifications**
Shows friend requests, accepted requests, gifts bought, items completed, and groups you were added to.
They are saved, so you see the ones you missed while offline. The number next to *Notifications*
in the sidebar is how many are unread. *Mark all as read* clears it, and the switches under
*What you get notified about* choose which kinds you want.

## Project structure

```
iWish_server/src/main/java/com/mycompany/iwish_server/
  App.java                 server window
  Server.java              opens the database, listens on port 5000, sends each command to a handler
  ClientHandler.java       one thread per connected user
  FriendService.java       friends and friend requests
  WishListHandler.java     wish lists and items
  ContributionHandler.java chipping in and completing items
  ChatHandler.java         chats, secret gift groups, notifications

iWish_client/src/main/java/com/mycompany/iwish_client/
  App.java                 opens the app and switches screens
  ClientConnection.java    talks to the server (one line per request, parts split by "|")
  Inbox.java               keeps chats, groups and notifications while the app is open
  *Controller.java         one controller per screen (.fxml + .css in src/main/resources)
  GiftVideoPopup.java      the video shown when your wish reaches 100%
                           (src/main/resources/com/mycompany/iwish_client/videos/gift.mp4)
```

## Common problems

| Problem | Fix |
|---|---|
| Client says it can't connect | Server not running, wrong `SERVER_IP`, different network, or the firewall is blocking port 5000 |
| Server shows a database error | Start Java DB first and check the database name, user and password |
| Adding an item fails | The `ITEMS` table is missing `CATEGORY`, `NOTE` or `IS_VISIBLE` (see step 1) |
| Video doesn't play | Make sure `javafx-media` is in the client's `pom.xml` and `videos/gift.mp4` is in the resources |
