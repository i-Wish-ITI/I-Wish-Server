# i-Wish client-server protocol v1.0

The same file lives in both repos (client and server). Change it in both, in the same week, and tell the team.

## Transport

- TCP. The server listens on port 5005 (shown in the server window). Each client opens one socket after the sign-in screen and keeps it open, so the server can push notifications and chat messages.
- The server runs one thread per connected client.
- Every message is one JSON object on one line, UTF-8, ending with `\n` (use Gson).
- The client sends `PING` every 10 s; the server drops a client it has not heard from for 30 s.
- `ALREADY_ONLINE` is for a live session. If the old one has been silent for 15 s, a new `LOGIN` takes its place.

## Message shapes

```json
{"type":"CONTRIBUTE","id":17,"data":{"wish_id":3,"amount":200}}           request (client to server)
{"id":17,"status":"OK","data":{"collected":920,"percent":77,"status":"COLLECTING"}}      reply
{"id":17,"status":"ERROR","code":"AMOUNT_TOO_SMALL","data":{"min":60}}    error reply
{"type":"NOTIFY","data":{ ... notification ... }}                         push (no id)
```

- `id` is chosen by the client (a counter) and echoed in the reply, so the client can match replies to requests.
- The server takes the user from the connection (set at LOGIN), never from `data`. Every handler checks that the user is allowed: signed in, friends, owner, member.
- A request is handled, saved in one transaction, and only then answered.
- Any request before LOGIN or REGISTER gets `NOT_SIGNED_IN`. Unknown types get `UNKNOWN_REQUEST`. If the server fails while handling a request (a bug or a database error), the reply is `SERVER_ERROR`.

## Requests

| Type | data | OK data | Errors | Screen |
|---|---|---|---|---|
| REGISTER | full_name, email, password, birthday?, avatar | user_id | EMAIL_EXISTS, INVALID_DATA | C02 |
| LOGIN | email, password | user_id, full_name, avatar, unread | BAD_CREDENTIALS, ALREADY_ONLINE | C01 |
| LOGOUT | - | - | - | C16 |
| GET_PROFILE | - | profile | - | C16 |
| UPDATE_PROFILE | full_name, birthday, avatar, show_online | profile | INVALID_DATA | C16 |
| CHANGE_PASSWORD | old_password, new_password | - | WRONG_PASSWORD, INVALID_DATA | C16 |
| SEARCH_USERS | query (2+ letters) | users[{id, full_name, email, avatar, relation}] where relation = NONE, PENDING_SENT, PENDING_RECEIVED or FRIEND (never yourself) | - | C06 |
| SEND_FRIEND_REQUEST | to_user_id | request_id | ALREADY_FRIENDS, ALREADY_PENDING | C06 |
| GET_REQUESTS | - | received[], sent[] | - | C05 |
| ACCEPT_REQUEST / DECLINE_REQUEST / CANCEL_REQUEST | request_id | friend (accept only) | REQUEST_NOT_FOUND | C05 |
| GET_FRIENDS | - | friends[{id, full_name, avatar, online, birthday?}] | - | C04 |
| REMOVE_FRIEND | friend_id | - | NOT_FRIENDS | C04 |
| GET_CATALOG | query?, category? | items[{id, name, category, price, image_path}] | - | C08 |
| GET_IMAGE | image_path | bytes (Base64) | NOT_FOUND | C07, C08, C10 |
| ADD_WISH | catalog_item_id, price, note? | wish_id | DUPLICATE_ITEM, INVALID_PRICE | C08 |
| UPDATE_WISH | wish_id, price, note? | - | NOT_OWNER, INVALID_PRICE, PRICE_BELOW_COLLECTED | C08 |
| DELETE_WISH | wish_id | - | NOT_OWNER, HAS_CONTRIBUTIONS{count,total} | C09 |
| GET_MY_WISHES | - | items[{id, name, image_path, price, note, collected, percent, status}] (no contributor names) | - | C07 |
| GET_FRIEND_WISHES | friend_id | items[{... , collected, percent, status, contributors[{id, full_name, amount}]}] | NOT_FRIENDS | C10 |
| GET_FEED | - | items[{... , collected, percent, status, contributors[{id, full_name, amount}]}], the open wishes of all friends | - | C03 |
| CONTRIBUTE | wish_id, amount | collected, percent, status | AMOUNT_TOO_SMALL{min}, AMOUNT_TOO_BIG{max}, ITEM_COMPLETE, NOT_FRIENDS, IS_OWNER | C11 |
| GET_COMPLETION | wish_id | item, contributors[{full_name, amount}], video_key (owner only, status FUNDED) | NOT_OWNER, NOT_FUNDED | C15 |
| GET_CHATS | - | chats[{friend_id, full_name, avatar, online, last_from, last_text, last_time}], gift_chats[{wish_id, name, owner_name, last_from, last_from_name, last_text, last_time}] | - | C12 |
| GET_CHAT_HISTORY | friend_id | messages[{from, text, time}] | NOT_FRIENDS | C12 |
| SEND_CHAT | friend_id, text (1-500 chars) | time | NOT_FRIENDS, INVALID_DATA | C12 |
| JOIN_GIFT_CHAT | wish_id | - | NOT_FRIENDS, NOT_MEMBER (the owner always gets NOT_MEMBER) | C10, C13 |
| GET_GIFT_CHAT | wish_id | wish{id, owner_name, name, price, collected, percent, status}, members[{id, full_name, avatar}], messages[{from, text, time}] | NOT_MEMBER | C13 |
| SEND_GIFT_CHAT | wish_id, text (1-500 chars) | time | NOT_MEMBER, INVALID_DATA | C13 |
| GET_NOTIFICATIONS | - | notifications[{id, type, message, wish_id, from, read, time}] | - | C14 |
| MARK_READ | notification_id, or all: true | - | - | C14 |
| PING | - | - | - | all |

`profile` (GET_PROFILE and UPDATE_PROFILE replies) is `{user_id, full_name, email, birthday, avatar, show_online}`. `birthday` is "yyyy-MM-dd" and is missing when the user has none. `show_online` is true or false, in UPDATE_PROFILE too. The email can't be changed.

In chat messages `from` is the sender's user id (`0` for a system line) and `time` is like "2026-12-18T18:42:10" (read it with LocalDateTime.parse). GET_CHAT_HISTORY is oldest first. GET_CHATS has every friend, newest chat first, and the `last_` fields are missing when you never wrote to that friend. Text is trimmed before it is saved.

Secret gift chats: GET_CHATS lists the ones you joined, newest first. Joining twice is fine. A member who is not a friend of the owner anymore gets NOT_MEMBER. The server adds a system line when someone joins and after every chip-in. The owner never gets anything from these chats.

## Pushes (server to client, no id)

| Type | data | When |
|---|---|---|
| NOTIFY | one notification (same shape as in GET_NOTIFICATIONS) | Any notification for this user, right after it is stored |
| CHAT_MESSAGE | from, from_name, text, time | A friend sent you a 1-to-1 message |
| GIFT_CHAT_MESSAGE | wish_id, from, from_name, text, time | A message or system line in a secret chat you are a member of (no from_name on a system line) |
| FRIENDS_CHANGED | - | A friend removed you (refresh the list silently) |
| SERVER_STOPPING | - | The admin pressed STOP |
| KICKED | - | The admin kicked you (go back to C01) |

Who gets which notification:
- FRIEND_REQUEST: the person you sent the request to
- REQUEST_ACCEPTED: the person who sent the request
- PROGRESS: everyone else who contributed to that wish (never the owner)
- PRICE_CHANGED: the contributors of that wish
- GIFT_COMPLETE: all contributors, when the total reaches the price
- GIFT_READY: the owner, once, with the buyers' names (the video comes from GET_COMPLETION)

The owner of a wish gets nothing about it until GIFT_READY.

## Chat files (server only)

- 1-to-1: `data/chats/1to1/<smallerId>_<biggerId>.txt`
- Secret gift chat: `data/chats/gift/item_<wishId>.txt`
- One line per message: `2026-12-18T18:42:10|<userId>|<text>`. In the text, `\` is written `\\`, `|` is written `\|` and a new line is written `\n`. System lines (for example "Mona chipped in EGP 200, now 60%") use user id `0`.
- Append only, written by the server's own code, synchronized per file. The apps have no feature that edits or deletes lines, and clients never get a file, only GET_CHAT_HISTORY / GET_GIFT_CHAT replies.
