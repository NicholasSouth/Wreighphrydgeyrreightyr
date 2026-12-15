package servlet;

import com.google.gson.JsonObject;
import service.InventoryService;
import util.ApiException;
import util.Auth;
import util.Http;

import javax.servlet.annotation.WebServlet;
import javax.servlet.http.HttpServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.sql.SQLException;
import java.time.LocalDate;

/**
 * Food inventory (one row = one batch of a product with one expiration date).
 *
 * GET    /api/inventory              active batches (quantity > 0) of one fridge. Options: ?device=ID  ?all=1  ?barcode=...
 * POST   /api/inventory              add food ("Scan IN" or manual) to one fridge: {"device":ID, ...}; "device" may be left out when the account has one fridge
 * PUT    /api/inventory/{batchId}    edit a batch (quantity, unit, expirationDate, productName, ...)
 * DELETE /api/inventory/{batchId}    remove a batch completely
 */
@WebServlet("/api/inventory/*")
public class InventoryServlet extends HttpServlet {
    private static final long serialVersionUID = 1L;
    private static final int MAX_QTY = InventoryService.MAX_QTY;

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        try {
            boolean all = "1".equals(req.getParameter("all"));
            Http.json(resp, 200, InventoryService.list(Auth.userId(req), Http.optIntParam(req, "device"), all, req.getParameter("barcode")));
        } catch (SQLException | ApiException e) {
            Http.fail(resp, e);
        }
    }

    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        JsonObject b = Http.body(req, resp);
        if (b == null) return;

        String barcode, name, brand, category, unit;
        Integer device;
        int qty;
        LocalDate expiry;
        try {
            device = Http.integer(b, "device");
            barcode = Http.str(b, "barcode");
            name = Http.str(b, "productName");
            brand = Http.str(b, "brand");
            category = Http.str(b, "category");
            unit = Http.str(b, "unit");
            Integer q = Http.integer(b, "quantity");
            if (barcode == null || barcode.isEmpty() || barcode.length() > 50)
                throw new IllegalArgumentException("'barcode' is required (max 50 characters)");
            if (q == null || q < 1 || q > MAX_QTY)
                throw new IllegalArgumentException("'quantity' must be between 1 and " + MAX_QTY);
            qty = q;
            if (unit == null || unit.isEmpty()) unit = "piece";
            if (unit.length() > 30) throw new IllegalArgumentException("'unit' is too long");
            expiry = Http.date(Http.str(b, "expirationDate"), "expirationDate");
        } catch (IllegalArgumentException e) {
            Http.error(resp, 400, e.getMessage());
            return;
        }

        try {
            Http.json(resp, 201, InventoryService.add(Auth.userId(req), device, barcode, name, brand, category, qty, unit, expiry));
        } catch (SQLException | ApiException e) {
            Http.fail(resp, e);
        }
    }

    @Override
    protected void doPut(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        long id = Http.pathId(req);
        if (id < 0) {
            Http.error(resp, 400, "Use PUT /api/inventory/{batchId}");
            return;
        }
        JsonObject b = Http.body(req, resp);
        if (b == null) return;

        Integer qty;
        String unit, name, brand, category;
        LocalDate expiry = null;
        try {
            qty = Http.integer(b, "quantity");
            if (qty != null && (qty < 0 || qty > MAX_QTY))
                throw new IllegalArgumentException("'quantity' must be between 0 and " + MAX_QTY);
            unit = Http.str(b, "unit");
            if (unit != null && (unit.isEmpty() || unit.length() > 30))
                throw new IllegalArgumentException("'unit' must be 1 to 30 characters");
            String e = Http.str(b, "expirationDate");
            if (e != null) expiry = Http.date(e, "expirationDate");
            name = Http.str(b, "productName");
            if (name != null && (name.isEmpty() || name.length() > 150))
                throw new IllegalArgumentException("'productName' must be 1 to 150 characters");
            brand = Http.str(b, "brand");
            category = Http.str(b, "category");
        } catch (IllegalArgumentException e) {
            Http.error(resp, 400, e.getMessage());
            return;
        }

        try {
            InventoryService.update(Auth.userId(req), id, qty, unit, expiry, name, brand, category);
            Http.json(resp, 200, Http.map("ok", true));
        } catch (SQLException | ApiException e) {
            Http.fail(resp, e);
        }
    }

    @Override
    protected void doDelete(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        long id = Http.pathId(req);
        if (id < 0) {
            Http.error(resp, 400, "Use DELETE /api/inventory/{batchId}");
            return;
        }
        try {
            InventoryService.delete(Auth.userId(req), id);
            Http.json(resp, 200, Http.map("ok", true));
        } catch (SQLException | ApiException e) {
            Http.fail(resp, e);
        }
    }
}
