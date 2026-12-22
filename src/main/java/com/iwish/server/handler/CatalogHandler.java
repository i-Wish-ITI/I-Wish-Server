package com.iwish.server.handler;

import com.iwish.server.db.ItemDAO;
import com.iwish.server.model.CatalogItem;
import com.iwish.server.net.ClientHandler;
import com.iwish.server.net.Message;
import com.iwish.server.net.Protocol;
import com.iwish.server.net.RequestRouter;
import java.math.BigDecimal;

import java.sql.SQLException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class CatalogHandler {

    private final ItemDAO itemDAO = new ItemDAO();

    public void registerAll(RequestRouter router) {
        router.register(Protocol.GET_CATALOG, this::getCatalog);
    }

    private static class CatalogRequest {
        String query;
        String category;
    }

    private String getCatalog(Message request, ClientHandler client) throws SQLException {

        int requestId = request.getId() == null ? 0 : request.getId();

        CatalogRequest data;

        try {
            data = request.getData(CatalogRequest.class);
        } catch (RuntimeException e) {
            return Message.error(requestId, Protocol.INVALID_DATA).toLine();
        }

        String query = data == null ? null : data.query;
        String category = data == null ? null : data.category;

        List<CatalogItem> items = itemDAO.search(query, category);

        Map<String, Object> response = new LinkedHashMap<>();
        response.put("items", items);

        return Message.ok(requestId, response).toLine();
    }

    public ItemDAO.AddItemResult insertItem(String name, String description, String category,
                                       BigDecimal price, String imagePath) throws SQLException {
        return itemDAO.addItem(name, description, category, price, imagePath);
    }

    public ItemDAO.CatalogMutationResult updateCatalog(int itemId, String name, String description,
                                                       String category, BigDecimal price,
                                                       String imagePath) throws SQLException {
        return itemDAO.updateCatalog(itemId, name, description, category, price, imagePath);
    }

    public ItemDAO.CatalogMutationResult deleteCatalog(int itemId) throws SQLException {
        return itemDAO.deleteCatalog(itemId);
    }
}