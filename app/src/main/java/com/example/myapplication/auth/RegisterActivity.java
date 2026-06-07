package com.example.myapplication.auth;

import android.os.Bundle;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.example.myapplication.R;
import com.example.myapplication.data.SessionManager;
import com.example.myapplication.data.UserDatabaseHelper;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.textfield.TextInputEditText;

public class RegisterActivity extends AppCompatActivity {

    private UserDatabaseHelper userDb;
    private SessionManager sessionManager;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_register);
        userDb = new UserDatabaseHelper(this);
        sessionManager = new SessionManager(this);

        TextInputEditText nameInput = findViewById(R.id.inputName);
        TextInputEditText emailInput = findViewById(R.id.inputEmail);
        TextInputEditText passwordInput = findViewById(R.id.inputPassword);
        TextInputEditText confirmInput = findViewById(R.id.inputConfirmPassword);
        MaterialButton registerButton = findViewById(R.id.btnRegister);

        registerButton.setOnClickListener(v -> {
            String name = textOf(nameInput);
            String email = textOf(emailInput);
            String password = textOf(passwordInput);
            String confirm = textOf(confirmInput);

            if (name.isEmpty() || email.isEmpty() || password.isEmpty()) {
                toast(R.string.error_empty_fields);
                return;
            }
            if (password.length() < 6) {
                toast(R.string.error_password_short);
                return;
            }
            if (!password.equals(confirm)) {
                toast(R.string.error_password_mismatch);
                return;
            }

            long userId = userDb.register(email, password, name);
            if (userId < 0) {
                toast(R.string.error_email_exists);
                return;
            }
            sessionManager.saveSession(userId, email.toLowerCase(), name);
            toast(R.string.register_success);
            finish();
        });
    }

    private String textOf(TextInputEditText editText) {
        return editText.getText() != null ? editText.getText().toString().trim() : "";
    }

    private void toast(int resId) {
        Toast.makeText(this, resId, Toast.LENGTH_SHORT).show();
    }
}
