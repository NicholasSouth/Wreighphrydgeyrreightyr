const $ = id => document.getElementById(id);

$('pwForm').addEventListener('submit', async e => {
  e.preventDefault();
  if ($('newPass').value !== $('newPass2').value) { showMsg($('pwMsg'), 'The two new passwords are not the same.', false); return; }
  try {
    await api('auth/change-password', { method: 'POST',
      body: { currentPassword: $('curPass').value, newPassword: $('newPass').value } });
    $('pwForm').reset();
    showMsg($('pwMsg'), 'Your password was changed.', true);
  } catch (err) {
    showMsg($('pwMsg'), err.message, false);
  }
});
