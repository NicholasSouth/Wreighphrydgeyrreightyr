<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<jsp:include page="reusables/header.jsp">
	<jsp:param name="title" value="Account"/>
	<jsp:param name="active" value="account.jsp"/>
</jsp:include>
<main>
	<h1>Account</h1>

	<div class="card">
		<h2>Change password</h2>
		<form id="pwForm" autocomplete="off">
			<div class="row">
				<div><label for="curPass">Current password</label><input id="curPass" type="password" autocomplete="current-password" required></div>
			</div>
			<div class="row">
				<div><label for="newPass">New password (at least 8 characters)</label><input id="newPass" type="password" minlength="8" maxlength="100" autocomplete="new-password" required></div>
				<div><label for="newPass2">Repeat the new password</label><input id="newPass2" type="password" minlength="8" maxlength="100" autocomplete="new-password" required></div>
			</div>
			<button class="primary" type="submit">Change password</button>
			<div id="pwMsg" class="msg"></div>
		</form>
		<p class="muted">Forgot the current password? Log out and use &ldquo;Forgot password?&rdquo; on the login page.</p>
	</div>
</main>
<script src="scripts/app.js"></script>
<script src="scripts/account.js"></script>
</body>
</html>