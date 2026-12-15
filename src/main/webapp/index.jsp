<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<jsp:include page="reusables/header.jsp">
	<jsp:param name="title" value="Dashboard"/>
	<jsp:param name="active" value="index.jsp"/>
</jsp:include>
<main>
	<h1>Dashboard</h1>
	<div class="toolbar hidden" id="fridgeBar">
		<label for="fridgeSel">Fridge</label>
		<select id="fridgeSel" class="auto"></select>
	</div>
	<div id="banner" class="banner"></div>

	<div class="grid cols-4">
		<div class="card tile">
			<div class="label">Temperature</div>
			<div class="value" id="temp">--</div>
			<div class="sub" id="tempSub">&nbsp;</div>
			<div class="gauge" id="tempGauge" aria-hidden="true"><i></i></div>
		</div>
		<div class="card tile">
			<div class="label">Door</div>
			<div class="value" id="door">--</div>
			<div class="sub" id="doorSub">&nbsp;</div>
		</div>
		<div class="card tile">
			<div class="label">Sensor</div>
			<div class="value" id="online">--</div>
			<div class="sub" id="onlineSub">&nbsp;</div>
		</div>
		<div class="card tile">
			<div class="label">Food in fridge</div>
			<div class="value" id="units">--</div>
			<div class="sub" id="unitsSub">&nbsp;</div>
		</div>
	</div>

	<div class="card">
		<div class="toolbar">
			<h2>Temperature history</h2>
			<span class="spacer"></span>
			<select id="range" class="auto">
				<option value="1">Last hour</option>
				<option value="6">Last 6 hours</option>
				<option value="24">Last 24 hours</option>
			</select>
		</div>
		<div class="chart-box"><canvas id="chart"></canvas></div>
	</div>

	<div class="grid cols-2">
		<div class="card">
			<div class="toolbar">
				<h2>Alerts</h2>
				<span class="spacer"></span>
				<button class="small" id="readAll">Mark all read</button>
			</div>
			<div id="alerts"><span class="muted">No alerts yet.</span></div>
		</div>
		<div class="card">
			<div class="toolbar">
				<h2>Needs attention</h2>
				<span class="spacer"></span>
				<a class="btn small" href="scan.jsp">Scan barcode</a>
			</div>
			<div class="table-wrap">
				<table>
					<thead>
						<tr>
							<th>Food</th>
							<th>Qty</th>
							<th>Expires</th>
							<th>Status</th>
						</tr>
					</thead>
					<tbody id="attention">
						<tr>
							<td colspan="4" class="muted">Nothing to show.</td>
						</tr>
					</tbody>
				</table>
			</div>
		</div>
	</div>
</main>

<script src="scripts/lib/chart.umd.js"></script>
<script src="scripts/app.js"></script>
<script src="scripts/dashboard.js"></script>
</body>
</html>