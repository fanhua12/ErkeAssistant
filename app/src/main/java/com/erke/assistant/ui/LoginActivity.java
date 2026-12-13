package com.erke.assistant.ui;

import android.content.Intent;
import android.os.Bundle;
import android.widget.Button;
import android.widget.EditText;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.erke.assistant.R;
import com.erke.assistant.net.Api;
import com.erke.assistant.net.DmClient;
import com.erke.assistant.util.Async;

/** 登录页：账号 + 密码登录到梦空间，成功后保存 uid/token 进入主界面。 */
public class LoginActivity extends AppCompatActivity {

    private EditText accountEdit;
    private EditText passwordEdit;
    private Button loginButton;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (Api.get(this).session().isLoggedIn()) {
            enterMain();
            return;
        }
        setContentView(R.layout.activity_login);
        accountEdit = findViewById(R.id.edit_account);
        passwordEdit = findViewById(R.id.edit_password);
        loginButton = findViewById(R.id.btn_login);
        loginButton.setOnClickListener(v -> login());
    }

    private void login() {
        String account = accountEdit.getText().toString().trim();
        String password = passwordEdit.getText().toString().trim();
        if (account.isEmpty() || password.isEmpty()) {
            Toast.makeText(this, "请输入账号和密码", Toast.LENGTH_SHORT).show();
            return;
        }
        loginButton.setEnabled(false);
        loginButton.setText(R.string.login_progress);
        Api api = Api.get(this);
        Async.call(() -> api.client().loginAccount(account, password), (result, error) -> {
            if (isFinishing() || isDestroyed()) {
                return;
            }
            loginButton.setEnabled(true);
            loginButton.setText(R.string.btn_login);
            if (error != null) {
                Toast.makeText(this, "登录失败：" + error.getMessage(),
                        Toast.LENGTH_LONG).show();
                return;
            }
            api.session().save(result.uid, result.token, result.name, result.school);
            String who = result.name.isEmpty() ? result.uid : result.name;
            Toast.makeText(this, "登录成功：" + who, Toast.LENGTH_SHORT).show();
            enterMain();
        });
    }

    private void enterMain() {
        startActivity(new Intent(this, MainActivity.class));
        finish();
    }
}
