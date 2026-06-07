package com.example.myapplication.auth;

import android.content.Intent;
import android.os.Bundle;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.example.myapplication.MainActivity;
import com.example.myapplication.R;
import com.example.myapplication.data.SessionManager;
import com.example.myapplication.data.UserDatabaseHelper;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.textfield.TextInputEditText;

public class LoginActivity extends AppCompatActivity {

    private UserDatabaseHelper userDb;
    private SessionManager sessionManager;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        sessionManager = new SessionManager(this);
        if (sessionManager.isLoggedIn()) {
            openMain();
            return;
        }
        setContentView(R.layout.activity_login);
        userDb = new UserDatabaseHelper(this);

        TextInputEditText emailInput = findViewById(R.id.inputEmail);
        TextInputEditText passwordInput = findViewById(R.id.inputPassword);
        MaterialButton loginButton = findViewById(R.id.btnLogin);
        MaterialButton registerLink = findViewById(R.id.btnGoRegister);

        loginButton.setOnClickListener(v -> {
            String email = textOf(emailInput);
            String password = textOf(passwordInput);
            if (email.isEmpty() || password.isEmpty()) {
                toast(R.string.error_empty_fields);
                return;
            }
            UserDatabaseHelper.UserRecord user = userDb.login(email, password);
            if (user == null) {
                toast(R.string.error_login_failed);
                return;
            }
            sessionManager.saveSession(user.id, user.email, user.displayName);
            openMain();
        });

        registerLink.setOnClickListener(v ->
                startActivity(new Intent(this, RegisterActivity.class)));
    }

    private void openMain() {
        startActivity(new Intent(this, MainActivity.class));
        finish();
    }

    private String textOf(TextInputEditText editText) {
        return editText.getText() != null ? editText.getText().toString().trim() : "";
    }

    private void toast(int resId) {
        Toast.makeText(this, resId, Toast.LENGTH_SHORT).show();
    }
}
