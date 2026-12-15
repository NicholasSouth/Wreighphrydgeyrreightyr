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

/**
 * "Scan OUT": remove food.
 * Add "device":ID to say which fridge (may be left out when the account has one fridge).
 * POST /api/scan-out  {"barcode":"893...", "quantity":1}              -> from the batch that expires first (FEFO)
 *                     {"barcode":"893...", "all":true}                -> everything of that product
 *                     {"barcode":"893...", "quantity":1, "batchId":5} -> from one chosen batch
 */
@WebServlet("/api/scan-out")
public class ScanOutServlet extends HttpServlet {
    private static final long serialVersionUID = 1L;

    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        JsonObject b = Http.body(req, resp);
        if (b == null) return;

        String barcode;
        int wanted;
        boolean all;
        Integer batchId, device;
        try {
            device = Http.integer(b, "device");
            barcode = Http.str(b, "barcode");
            if (barcode == null || barcode.isEmpty()) throw new IllegalArgumentException("'barcode' is required");
            Boolean a = Http.bool(b, "all");
            all = a != null && a;
            Integer q = Http.integer(b, "quantity");
            wanted = q == null ? 1 : q;
            if (!all && wanted < 1) throw new IllegalArgumentException("'quantity' must be at least 1");
            batchId = Http.integer(b, "batchId");
        } catch (IllegalArgumentException e) {
            Http.error(resp, 400, e.getMessage());
            return;
        }

        try {
            Http.json(resp, 200, InventoryService.scanOut(Auth.userId(req), device, barcode, wanted, all, batchId));
        } catch (SQLException | ApiException e) {
            Http.fail(resp, e);
        }
    }
}
