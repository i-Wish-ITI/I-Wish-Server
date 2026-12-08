# i-Wish Server

Server for i-Wish, our ITI Java project. It has the admin window, the socket server the clients connect to, the database (embedded Derby) and the chat files.

Client repo: https://github.com/i-Wish-ITI/I-Wish-Client

## Team

- Mazen Tamer
- Ahmed Elsayed
- Zahira Hamza

## How to run

1. Install JDK 17. The database is embedded, so there is nothing else to install.
2. Open the project in NetBeans and press Run, or run `mvn javafx:run`.
3. Clients connect to this PC's IP address on port 5005 (allow it in the firewall).

## Docs

- [UI design (Figma)](https://www.figma.com/design/umRQy0HzjRYmX1gEDEaNod)
- [Protocol](docs/PROTOCOL.md)
- [Trello board](https://trello.com/b/ArCRdyE9/iti-java-project)
