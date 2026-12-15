<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<!DOCTYPE html>
<html lang="en">
<head>
	<meta charset="UTF-8">
	<meta name="viewport" content="width=device-width, initial-scale=1">
	<title>Wreighphrydgeyrreightyr - ${param.title}</title>
	<script src="scripts/theme.js"></script>
	<link rel="stylesheet" href="styles/style.css">
</head>
<body>
	<nav id="nav">
		<span class="brand">
			<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
				<rect x="5" y="2" width="14" height="20" rx="3.5"/>
				<path d="M5 10h14M9 5.5v1.5M9 13v3"/>
			</svg>
			Wreighphrydgeyrreightyr
		</span>
		<div class="nav-links">
			<a href="index.jsp"${param.active == 'index.jsp' ? ' class="active"' : ''}>Dashboard</a>
			<a href="inventory.jsp"${param.active == 'inventory.jsp' ? ' class="active"' : ''}>Inventory</a>
			<a href="scan.jsp"${param.active == 'scan.jsp' ? ' class="active"' : ''}>Scan barcode</a>
			<a href="devices.jsp"${param.active == 'devices.jsp' ? ' class="active"' : ''}>My fridges</a>
			<a href="account.jsp"${param.active == 'account.jsp' ? ' class="active"' : ''}>Account</a>
			<a href="https://nicholassouth.github.io/wifi-setup" target="_blank" rel="noopener">Wi-Fi setup</a>
		</div>
		<span class="nav-user">
			<span id="who"></span>
			<span data-theme-controls></span>
			<button class="small" id="logoutBtn" type="button">Log out</button>
		</span>
	</nav>