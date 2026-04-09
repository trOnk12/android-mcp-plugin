package dev.androidmcp.sample

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

class LoginActivity : AppCompatActivity() {

    companion object {
        const val VALID_EMAIL = "test@demo.com"
        const val VALID_PASSWORD = "password123"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_login)

        val emailField = findViewById<EditText>(R.id.editTextEmail)
        val passwordField = findViewById<EditText>(R.id.editTextPassword)
        val loginButton = findViewById<Button>(R.id.buttonLogin)
        val errorText = findViewById<TextView>(R.id.textViewError)

        loginButton.setOnClickListener {
            val email = emailField.text.toString().trim()
            val password = passwordField.text.toString()

            if (email == VALID_EMAIL && password == VALID_PASSWORD) {
                errorText.visibility = View.GONE
                val intent = Intent(this, HomeActivity::class.java)
                intent.putExtra("user_email", email)
                startActivity(intent)
                finish()
            } else {
                errorText.text = "Invalid email or password. Please try again."
                errorText.visibility = View.VISIBLE
                passwordField.text.clear()
            }
        }
    }
}
