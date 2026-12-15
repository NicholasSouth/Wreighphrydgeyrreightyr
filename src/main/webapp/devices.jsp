<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<jsp:include page="reusables/header.jsp">
	<jsp:param name="title" value="My fridges"/>
	<jsp:param name="active" value="devices.jsp"/>
</jsp:include>
<main>
	<h1>My fridges</h1>

	<div class="card">
		<h2>Link a fridge to your account</h2>
		<p class="muted">Type the product key of the fridge. The same key must be saved in the fridge
			(see the firmware guide: <code>KEY=...</code> over USB or Bluetooth). Readings that carry this key will appear in your account only.</p>
		<form id="form" autocomplete="off">
			<div class="row">
				<div><label for="productKey">Product key</label><input id="productKey" required maxlength="40" placeholder="FR-XXXX-XXXX-XXXX-XXXX" autocapitalize="characters" spellcheck="false"></div>
				<div><label for="name">Name (optional)</label><input id="name" maxlength="60" placeholder="Kitchen fridge"></div>
			</div>
			<button class="primary" type="submit">Link this fridge</button>
			<div id="formMsg" class="msg"></div>
		</form>
	</div>

	<div class="card">
		<h2>Linked fridges</h2>
		<div class="table-wrap">
			<table>
				<thead>
					<tr>
						<th>Name</th>
						<th>Product key</th>
						<th>Last data</th>
						<th></th>
					</tr>
				</thead>
				<tbody id="rows">
					<tr>
						<td colspan="4" class="muted">Loading...</td>
					</tr>
				</tbody>
			</table>
		</div>
	</div>
</main>
<script src="scripts/app.js"></script>
<script src="scripts/devices.js"></script>
</body>
</html>