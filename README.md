# i-Wish Server

Server for i-Wish, our ITI Java project. It has the admin window, the socket server the clients connect to, the database (embedded Derby) and the chat files.

Client repo: https://github.com/i-Wish-ITI/I-Wish-Client

## Team

- Mazen Tamer
- Ahmed Elsayed
- Zahira Hamza

## How to run

You need JDK 17 or newer.

1. Open the project in NetBeans and press Run, or run `mvn javafx:run` in the project folder.
2. Press Start server at the top of the window. The status changes to RUNNING.
3. The address next to the status (for example 192.168.1.20:5005) is what the clients type on their sign in screen.

To run it without NetBeans, build the JAR with `mvn -Pjar package` and start it with:

```
java -jar target/iwish-server.jar
```

The JAR works on Windows, Linux and Apple silicon Macs. The `data` folder is made in the folder you start it from.

All the PCs must be on the same network. If a client can't connect, allow port 5005 in the firewall of the server PC.

## Database

There is nothing to install. The first time the server starts it creates the database in `data/iwishdb` with the tables (`db/schema.sql`) and some demo data (`db/seed.sql`). Chats are saved as text files in `data/chats`.

To go back to the demo data, close the server, delete the `data` folder, and start it again. This deletes every account, wish and chat that was added.

Demo accounts, all with the password `Password1`:

| Name | Email |
|---|---|
| Zeinab Hamdy | zeinab@mail.com |
| Sara Ali | sara@mail.com |
| Omar Khaled | omar@mail.com |
| Mona Samy | mona@mail.com |
| Hady Wael | hady@mail.com |
| Nour Hany | nour@mail.com |

## How to use

- Dashboard: users, online clients, wishes, and the money collected so far.
- Clients: who is connected now (Kick disconnects one of them) and everyone who has registered.
- Catalog: the items users can wish for. Fill in New item and press Add item to add one. Choose picture takes a PNG or JPG from the PC (it is saved in data/images). Import from web adds products from Fake Store API (or DummyJSON if it is not reachable) and needs internet on the server PC.
- Logs: every request the server gets, and any errors.
- Stop server disconnects the clients and sends them back to the sign in screen. Nothing is lost, press Start server to continue.

## Docs

- [User guide](https://github.com/i-Wish-ITI/I-Wish-Client/blob/develop/docs/USER_GUIDE.md)
- [Protocol](docs/PROTOCOL.md)
- [UI design (Figma)](https://www.figma.com/design/umRQy0HzjRYmX1gEDEaNod)
- [Trello board](https://trello.com/b/ArCRdyE9/iti-java-project)
