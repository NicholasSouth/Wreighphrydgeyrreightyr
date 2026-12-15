<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<jsp:include page="reusables/header.jsp">
	<jsp:param name="title" value="Scan barcode"/>
	<jsp:param name="active" value="scan.jsp"/>
</jsp:include>
<main>
	<h1>Scan barcode</h1>
	<div class="toolbar hidden" id="fridgeBar">
		<label for="fridgeSel">Fridge</label>
		<select id="fridgeSel" class="auto"></select>
	</div>

	<div class="card">
		<div class="toolbar">
			<div class="mode">
				<button id="modeIn" class="on" type="button">Scan IN (add food)</button>
				<button id="modeOut" type="button">Scan OUT (remove food)</button>
			</div>
		</div>

		<div id="reader"></div>
		<div class="toolbar">
			<button id="camBtn" type="button">Start camera</button>
			<span id="camNote" class="muted"></span>
		</div>

		<form id="manual" class="toolbar" autocomplete="off">
			<input id="code" placeholder="...or type / scan the barcode here" class="grow">
			<button class="primary" type="submit">Look up</button>
		</form>
		<div id="msg" class="msg"></div>
	</div>

	<div class="card hidden" id="panel"></div>
</main>

<script src="scripts/lib/html5-qrcode.min.js"></script>
<script src="scripts/app.js"></script>
<script src="scripts/scan.js"></script>
</body>
</html>