const $ = id => document.getElementById(id);
let pendingEmail = '';   // the email that is being verified

function show(panel) {
  ['loginPanel', 'registerPanel', 'verifyPanel', 'forgotPanel', 'resetPanel'].forEach(p => $(p).classList.toggle('hidden', p !== panel));
  $('msg').className = 'msg';
}

function askForCode(email, text) {
  pendingEmail = email;
  $('verifyText').textContent = text.replace('{email}', email);
  $('vCode').value = '';
  show('verifyPanel');
  $('vCode').focus();
}

$('toRegister').onclick = () => show('registerPanel');
$('toLogin1').onclick = () => show('loginPanel');
$('toLogin2').onclick = () => show('loginPanel');

// ---- log in ----
$('loginForm').addEventListener('submit', async e => {
  e.preventDefault();
  const email = $('lEmail').value.trim();
  try {
    await api('auth/login', { method: 'POST', body: { email, password: $('lPass').value } });
    location.href = 'index.jsp';
  } catch (err) {
    if (err.code === 'NOT_VERIFIED') {
      askForCode(email, 'This email is not verified yet. Enter the 6-digit code we sent to {email}, or press "Send a new code".');
    } else {
      showMsg($('msg'), err.message, false);
    }
  }
});

// ---- create an account ----
$('registerForm').addEventListener('submit', async e => {
  e.preventDefault();
  if ($('rPass').value !== $('rPass2').value) { showMsg($('msg'), 'The two passwords are not the same.', false); return; }
  const email = $('rEmail').value.trim();
  try {
    await api('auth/register', { method: 'POST',
      body: { email, password: $('rPass').value, productKey: $('rKey').value.trim() } });
    askForCode(email, 'We sent a 6-digit code to {email}. It works for 15 minutes.');
  } catch (err) {
    if (err.code === 'PENDING_VERIFICATION') {
      askForCode(email, 'A code was already sent to {email} and still works. Enter it, or press "Send a new code". '
        + 'Your first password stays; if you forget it, use "Forgot password?" after verifying.');
    } else {
      showMsg($('msg'), err.message, false);
    }
  }
});

// ---- verify the code ----
$('verifyForm').addEventListener('submit', async e => {
  e.preventDefault();
  try {
    const r = await api('auth/verify', { method: 'POST', body: { email: pendingEmail, code: $('vCode').value.trim() } });
    location.href = r.deviceLinked ? 'index.jsp' : 'devices.jsp';   // no fridge linked yet -> ask for the product key
  } catch (err) {
    showMsg($('msg'), err.message, false);
  }
});

$('resendBtn').onclick = async () => {
  try {
    await api('auth/resend', { method: 'POST', body: { email: pendingEmail } });
    showMsg($('msg'), 'If the account exists, a new code is on its way.', true);
  } catch (err) {
    showMsg($('msg'), err.message, false);
  }
};

// ---- forgot password ----
let resetEmail = '';   // the email whose password is being reset

$('toForgot').onclick = () => { $('fEmail').value = $('lEmail').value.trim(); show('forgotPanel'); $('fEmail').focus(); };
$('toLogin3').onclick = () => show('loginPanel');
$('toLogin4').onclick = () => show('loginPanel');

$('forgotForm').addEventListener('submit', async e => {
  e.preventDefault();
  const email = $('fEmail').value.trim();
  try {
    await api('auth/forgot', { method: 'POST', body: { email } });
    resetEmail = email;
    // same text whether the account exists or not
    $('resetText').textContent = 'If an account exists for ' + email + ', we sent it a 6-digit code. It works for 15 minutes.';
    $('resetForm').reset();
    show('resetPanel');
    $('pCode').focus();
  } catch (err) {
    showMsg($('msg'), err.message, false);
  }
});

$('resetForm').addEventListener('submit', async e => {
  e.preventDefault();
  if ($('pPass').value !== $('pPass2').value) { showMsg($('msg'), 'The two passwords are not the same.', false); return; }
  try {
    await api('auth/reset', { method: 'POST',
      body: { email: resetEmail, code: $('pCode').value.trim(), newPassword: $('pPass').value } });
    $('lEmail').value = resetEmail;
    $('lPass').value = '';
    show('loginPanel');
    showMsg($('msg'), 'Your password was changed. Log in with the new password.', true);
    $('lPass').focus();
  } catch (err) {
    showMsg($('msg'), err.message, false);
  }
});

$('resendReset').onclick = async () => {
  try {
    await api('auth/forgot', { method: 'POST', body: { email: resetEmail } });
    showMsg($('msg'), 'If the account exists, a new code is on its way (one per minute at most).', true);
  } catch (err) {
    showMsg($('msg'), err.message, false);
  }
};
