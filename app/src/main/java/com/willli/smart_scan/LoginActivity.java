package com.willli.smart_scan;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ObjectAnimator;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.Handler;
import android.view.View;
import android.view.animation.AccelerateDecelerateInterpolator;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ProgressBar;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.textfield.TextInputLayout;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public class LoginActivity extends AppCompatActivity {

  private EditText etUsername;
  private EditText etPassword;
  private Button btnLogin;
  private ProgressBar progressBar;
  private TextInputLayout usernameLayout;
  private TextInputLayout passwordLayout;
  private SharedPreferences sharedPreferences;
  private Handler handler = new Handler();

  @Override
  protected void onCreate(Bundle savedInstanceState) {
    super.onCreate(savedInstanceState);
    setContentView(R.layout.activity_login);

    // 初始化 SharedPreferences
    sharedPreferences = getSharedPreferences("SmartScanPrefs", MODE_PRIVATE);

    // 检查是否已经登录
    boolean isLoggedIn = sharedPreferences.getBoolean("isLoggedIn", false);
    if (isLoggedIn) {
      // 如果已经登录，直接跳转到主页
      startMainActivity();
      return;
    }

    initViews();
    setupClickListeners();
  }

  private void initViews() {
    etUsername = findViewById(R.id.et_username);
    etPassword = findViewById(R.id.et_password);
    btnLogin = findViewById(R.id.btn_login);
    progressBar = findViewById(R.id.progress_bar);
    usernameLayout = findViewById(R.id.username_layout);
    passwordLayout = findViewById(R.id.password_layout);

    // 添加入场动画
    addEnterAnimations();
  }

  private void setupClickListeners() {
    btnLogin.setOnClickListener(new View.OnClickListener() {
      @Override
      public void onClick(View v) {
        performLogin();
      }
    });
  }

  private void performLogin() {
    String username = etUsername.getText().toString().trim();
    String password = etPassword.getText().toString().trim();

    // 清除之前的错误提示
    usernameLayout.setError(null);
    passwordLayout.setError(null);

    // 验证用户名不为空
    if (username.isEmpty()) {
      usernameLayout.setError("请输入用户名");
      etUsername.requestFocus();
      return;
    }

    // 验证密码不为空
    if (password.isEmpty()) {
      passwordLayout.setError("请输入密码");
      etPassword.requestFocus();
      return;
    }

    // 显示加载状态
    showLoading(true);

    // 模拟网络请求延迟，提供更好的用户体验
    handler.postDelayed(new Runnable() {
      @Override
      public void run() {
        // 验证密码
        if (validatePassword(password)) {
          // 登录成功
          onLoginSuccess(username);
        } else {
          // 登录失败
          showLoading(false);
          passwordLayout.setError("密码错误，请检查后重试");
          etPassword.requestFocus();

          // 添加震动动画
          addShakeAnimation(passwordLayout);
        }
      }
    }, 1500); // 1.5秒延迟，模拟真实登录验证过程
  }

  private void onLoginSuccess(String username) {
    // 保存登录状态
    SharedPreferences.Editor editor = sharedPreferences.edit();
    editor.putBoolean("isLoggedIn", true);
    editor.putString("username", username);
    editor.apply();

    // 显示成功提示
    Toast.makeText(this, "登录成功，欢迎回来！", Toast.LENGTH_SHORT).show();

    // 延迟跳转，让用户看到成功状态
    handler.postDelayed(new Runnable() {
      @Override
      public void run() {
        startMainActivity();
      }
    }, 500);
  }

  private void showLoading(boolean isLoading) {
    if (isLoading) {
      btnLogin.setEnabled(false);
      btnLogin.setText("登录中...");
      progressBar.setVisibility(View.VISIBLE);
      etUsername.setEnabled(false);
      etPassword.setEnabled(false);
    } else {
      btnLogin.setEnabled(true);
      btnLogin.setText("登录");
      progressBar.setVisibility(View.GONE);
      etUsername.setEnabled(true);
      etPassword.setEnabled(true);
    }
  }

  private void addEnterAnimations() {
    // 为登录卡片添加进入动画
    View loginCard = findViewById(R.id.login_card);
    View logoContainer = findViewById(R.id.logo_container);

    // 初始状态设置
    loginCard.setTranslationY(300f);
    loginCard.setAlpha(0f);
    logoContainer.setScaleX(0.5f);
    logoContainer.setScaleY(0.5f);
    logoContainer.setAlpha(0f);

    // Logo动画
    ObjectAnimator logoScaleX = ObjectAnimator.ofFloat(logoContainer, "scaleX", 0.5f, 1.0f);
    ObjectAnimator logoScaleY = ObjectAnimator.ofFloat(logoContainer, "scaleY", 0.5f, 1.0f);
    ObjectAnimator logoAlpha = ObjectAnimator.ofFloat(logoContainer, "alpha", 0f, 1f);

    logoScaleX.setDuration(800);
    logoScaleY.setDuration(800);
    logoAlpha.setDuration(800);
    logoScaleX.setInterpolator(new AccelerateDecelerateInterpolator());
    logoScaleY.setInterpolator(new AccelerateDecelerateInterpolator());

    logoScaleX.start();
    logoScaleY.start();
    logoAlpha.start();

    // 登录卡片动画
    ObjectAnimator cardTranslation = ObjectAnimator.ofFloat(loginCard, "translationY", 300f, 0f);
    ObjectAnimator cardAlpha = ObjectAnimator.ofFloat(loginCard, "alpha", 0f, 1f);

    cardTranslation.setDuration(600);
    cardAlpha.setDuration(600);
    cardTranslation.setStartDelay(300);
    cardAlpha.setStartDelay(300);
    cardTranslation.setInterpolator(new AccelerateDecelerateInterpolator());

    cardTranslation.start();
    cardAlpha.start();
  }

  private void addShakeAnimation(View view) {
    ObjectAnimator shake = ObjectAnimator.ofFloat(view, "translationX", 0, 25, -25, 25, -25, 15, -15, 6, -6, 0);
    shake.setDuration(600);
    shake.start();
  }

  private boolean validatePassword(String password) {
    // 生成当前日期的密码格式：YYYYMMDD
    String expectedPassword = getCurrentDatePassword();
    return expectedPassword.equals(password);
  }

  private String getCurrentDatePassword() {
    // 获取当前日期并格式化为 YYYYMMDD
    SimpleDateFormat sdf = new SimpleDateFormat("yyyyMMdd", Locale.getDefault());
    return sdf.format(new Date());
  }

  private void startMainActivity() {
    Intent intent = new Intent(LoginActivity.this, MainActivity.class);
    startActivity(intent);
    finish(); // 结束登录页面，防止用户按返回键回到登录页
  }

  @Override
  public void onBackPressed() {
    // 重写返回键，直接退出应用
    super.onBackPressed();
    finishAffinity(); // 关闭整个应用
  }
}
