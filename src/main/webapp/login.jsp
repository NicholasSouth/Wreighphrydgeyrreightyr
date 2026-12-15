<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" session="false" %>
<%
	// already logged in? go straight to the dashboard
	if (request.getSession(false) != null && request.getSession(false).getAttribute("userId") != null) {
		response.sendRedirect("index.jsp");
		return;
	}
%>
<!DOCTYPE html>
<html lang="en">
<head>
	<meta charset="UTF-8">
	<meta name="viewport" content="width=device-width, initial-scale=1">
	<title>Wreighphrydgeyrreightyr - Log in</title>
	<script src="scripts/theme.js"></script>
	<link rel="stylesheet" href="styles/style.css">
</head>
<body class="auth">
	<div class="auth-theme" data-theme-controls></div>
	<div class="auth-box">
		<h1>Wreighphrydgeyrreightyr</h1>

		<!-- Log in -->
		<div class="card" id="loginPanel">
			<h2>Log in</h2>
			<form id="loginForm">
				<div class="field"><label for="lEmail">Email</label><input id="lEmail" type="email" autocomplete="username" required></div>
				<div class="field"><label for="lPass">Password</label><input id="lPass" type="password" autocomplete="current-password" required></div>
				<button class="primary" type="submit">Log in</button>
			</form>
			<div class="links">
				<button class="linkbtn" type="button" id="toForgot">Forgot password?</button>
				<button class="linkbtn" type="button" id="toRegister">Create an account</button>
			</div>
		</div>

		<!-- Create an account -->
		<div class="card hidden" id="registerPanel">
			<h2>Create an account</h2>
			<form id="registerForm">
				<div class="field"><label for="rEmail">Email</label><input id="rEmail" type="email" autocomplete="username" required></div>
				<div class="field"><label for="rPass">Password (at least 8 characters)</label><input id="rPass" type="password" minlength="8" maxlength="100" autocomplete="new-password" required></div>
				<div class="field"><label for="rPass2">Repeat the password</label><input id="rPass2" type="password" minlength="8" maxlength="100" autocomplete="new-password" required></div>
				<div class="field">
					<label for="rKey">Product key of your fridge (optional, you can add it later)</label>
					<input id="rKey" placeholder="FR-XXXX-XXXX-XXXX-XXXX" maxlength="40" autocapitalize="characters" autocomplete="off" spellcheck="false">
				</div>
				<button class="primary" type="submit">Send me a verification code</button>
			</form>
			<div class="links">
				<span></span>
				<button class="linkbtn" type="button" id="toLogin1">I already have an account</button>
			</div>
		</div>

		<!-- Enter the code from the email -->
		<div class="card hidden" id="verifyPanel">
			<h2>Check your email</h2>
			<p id="verifyText" class="muted"></p>
			<form id="verifyForm">
				<div class="field"><input id="vCode" class="code-input" inputmode="numeric" pattern="[0-9]{6}" maxlength="6" autocomplete="one-time-code" placeholder="000000" required></div>
				<button class="primary" type="submit">Verify</button>
			</form>
			<div class="links">
				<button class="linkbtn" type="button" id="resendBtn">Send a new code</button>
				<button class="linkbtn" type="button" id="toLogin2">Back to log in</button>
			</div>
		</div>

		<!-- Forgot password: ask for the email -->
		<div class="card hidden" id="forgotPanel">
			<h2>Reset your password</h2>
			<p class="muted">Enter your email and we will send you a 6-digit code.</p>
			<form id="forgotForm">
				<div class="field"><label for="fEmail">Email</label><input id="fEmail" type="email" autocomplete="username" required></div>
				<button class="primary" type="submit">Send me a code</button>
			</form>
			<div class="links">
				<span></span>
				<button class="linkbtn" type="button" id="toLogin3">Back to log in</button>
			</div>
		</div>

		<!-- Forgot password: code + new password -->
		<div class="card hidden" id="resetPanel">
			<h2>Choose a new password</h2>
			<p id="resetText" class="muted"></p>
			<form id="resetForm">
				<div class="field"><label for="pCode">6-digit code</label><input id="pCode" class="code-input" inputmode="numeric" pattern="[0-9]{6}" maxlength="6" autocomplete="one-time-code" placeholder="000000" required></div>
				<div class="field"><label for="pPass">New password (at least 8 characters)</label><input id="pPass" type="password" minlength="8" maxlength="100" autocomplete="new-password" required></div>
				<div class="field"><label for="pPass2">Repeat the new password</label><input id="pPass2" type="password" minlength="8" maxlength="100" autocomplete="new-password" required></div>
				<button class="primary" type="submit">Change password</button>
			</form>
			<div class="links">
				<button class="linkbtn" type="button" id="resendReset">Send a new code</button>
				<button class="linkbtn" type="button" id="toLogin4">Back to log in</button>
			</div>
		</div>

		<div id="msg" class="msg"></div>
	</div>
	<script src="scripts/app.js"></script>
	<script src="scripts/login.js"></script>
</body>
</html>