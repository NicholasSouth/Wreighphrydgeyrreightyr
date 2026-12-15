package servlet;

import com.google.gson.JsonObject;
import service.ProductService;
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
 * The product catalog.
 * GET  /api/products?barcode=893...  : one product (404 if the barcode is unknown)
 * GET  /api/products                 : all products
 * POST /api/products                 : register a product {barcode, productName, brand, category}
 */
@WebServlet("/api/products")
public class ProductServlet extends HttpServlet {
    private static final long serialVersionUID = 1L;

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        String barcode = req.getParameter("barcode");
        try {
            if (barcode != null) Http.json(resp, 200, ProductService.find(Auth.userId(req), barcode));
            else Http.json(resp, 200, ProductService.list(Auth.userId(req)));
        } catch (SQLException | ApiException e) {
            Http.fail(resp, e);
        }
    }

    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        JsonObject b = Http.body(req, resp);
        if (b == null) return;
        String barcode, name, brand, category;
        try {
            barcode = Http.str(b, "barcode");
            name = Http.str(b, "productName");
            brand = Http.str(b, "brand");
            category = Http.str(b, "category");
            if (barcode == null || barcode.isEmpty() || barcode.length() > 50)
                throw new IllegalArgumentException("'barcode' is required (max 50 characters)");
            if (name == null || name.isEmpty() || name.length() > 150)
                throw new IllegalArgumentException("'productName' is required (max 150 characters)");
        } catch (IllegalArgumentException e) {
            Http.error(resp, 400, e.getMessage());
            return;
        }
        try {
            ProductService.register(Auth.userId(req), barcode, name, brand, category);
            Http.json(resp, 201, Http.map("ok", true));
        } catch (SQLException | ApiException e) {
            Http.fail(resp, e);
        }
    }
}
