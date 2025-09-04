#!/bin/bash

echo "Testing embedded Redis startup..."

# 编译项目
echo "Compiling project..."
mvn clean compile -q

# 启动应用并在后台运行
echo "Starting application..."
nohup mvn spring-boot:run > app.log 2>&1 &
APP_PID=$!

# 等待应用启动
echo "Waiting for application to start..."
sleep 10

# 检查应用日志
echo "Checking application logs..."
if grep -q "Embedded Redis server started successfully" app.log; then
    echo "✅ SUCCESS: Embedded Redis started successfully!"
elif grep -q "Failed to start embedded Redis" app.log; then
    echo "❌ FAILED: Embedded Redis failed to start"
    echo "Error details:"
    grep "Failed to start embedded Redis" app.log
else
    echo "⚠️  UNKNOWN: Could not determine Redis status"
fi

# 检查应用是否启动成功
if grep -q "Started ImServiceApplication" app.log; then
    echo "✅ SUCCESS: Application started successfully!"
else
    echo "❌ FAILED: Application failed to start"
fi

# 显示最后几行日志
echo ""
echo "Last 10 lines of application log:"
tail -10 app.log

# 清理
echo ""
echo "Stopping application..."
kill $APP_PID 2>/dev/null
wait $APP_PID 2>/dev/null

echo "Test completed."