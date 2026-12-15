<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<jsp:include page="reusables/header.jsp">
	<jsp:param name="title" value="Inventory"/>
	<jsp:param name="active" value="inventory.jsp"/>
</jsp:include>
<main>
	<h1>Food inventory</h1>
	<div class="toolbar hidden" id="fridgeBar">
		<label for="fridgeSel">Fridge</label>
		<select id="fridgeSel" class="auto"></select>
	</div>

	<div class="card">
		<h2 id="formTitle">Add food</h2>
		<form id="form" autocomplete="off">
			<input type="hidden" id="batchId">
			<div class="row">
				<div><label for="barcode">Barcode (or any code, e.g. MILK1)</label><input id="barcode" required maxlength="50"></div>
				<div><label for="productName">Product name</label><input id="productName" required maxlength="150"></div>
				<div><label for="brand">Brand</label><input id="brand" maxlength="100"></div>
				<div>
					<label for="category">Category</label>
					<input id="category" list="cats" maxlength="60">
					<datalist id="cats">
						<option>Dairy</option>
						<option>Meat</option>
						<option>Vegetables</option>
						<option>Fruit</option>
						<option>Drinks</option>
						<option>Eggs</option>
						<option>Leftovers</option>
					</datalist>
				</div>
			</div>
			<div class="row">
				<div><label for="quantity">Quantity</label><input id="quantity" type="number" min="0" max="100000" value="1" required></div>
				<div><label for="unit">Unit</label><input id="unit" value="piece" maxlength="30" required></div>
				<div><label for="expirationDate">Expiration date</label><input id="expirationDate" type="date" required></div>
			</div>
			<button class="primary" id="saveBtn" type="submit">Add to fridge</button>
			<button type="button" id="cancelBtn" class="hidden">Cancel edit</button>
			<div id="formMsg" class="msg"></div>
		</form>
	</div>

	<div class="card">
		<div class="toolbar">
			<h2>In the fridge</h2>
			<span class="spacer"></span>
			<label><input type="checkbox" id="showAll"> Show depleted</label>
		</div>
		<div class="table-wrap">
			<table>
				<thead>
					<tr>
						<th>Food</th>
						<th>Category</th>
						<th>Qty</th>
						<th>Expires</th>
						<th>Status</th>
						<th></th>
					</tr>
				</thead>
				<tbody id="rows">
					<tr>
						<td colspan="6" class="muted">Loading...</td>
					</tr>
				</tbody>
			</table>
		</div>
		<div id="listMsg" class="msg"></div>
	</div>
</main>
<script src="scripts/app.js"></script>
<script src="scripts/inventory.js"></script>
</body>
</html>