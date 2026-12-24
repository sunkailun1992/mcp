#!/bin/bash

# 修改APP_NAME为云效上的应用名
# 应用名不再带版本号；从旧名切过来的第一次部署前，先手动停掉按旧 jar 路径启动的进程，否则停不到它、健康检查还会被它应答。
APP_NAME=mcp


PROG_NAME=$0
ACTION=$1
APP_START_TIMEOUT=300    # 等待应用启动的时间
APP_PORT=7700          # 应用端口
# 应用健康检查URL。内部 HTTP 的安全模式是 off 时可用（健康检查免令牌）。
# 模式不是 off 时（Nacos fleet-security-policy.yaml 的 http.mode：permissive 或 strict，现在的模板是 strict）应用端口是 HTTPS，
# 这个明文探测通不过；strict 下管理端点还只放行带 prometheus 或 dev-tools 客户端证书的请求，没有证书回 403。
# 通不过时脚本会等满 APP_START_TIMEOUT 秒，报 app start failed 并以 1 退出，而应用可能已经正常起来：这时看启动日志和 Nacos 登记。
# 要在这两种模式下探测，得改成 https 并给出信任包，strict 下再带客户端证书和私钥；本脚本还没有做。
HEALTH_CHECK_URL=http://127.0.0.1:${APP_PORT}/actuator/health
APP_HOME=/home/admin/${APP_NAME} # 从package.tgz中解压出来的jar包放到这个目录下
JAR_NAME=${APP_HOME}/target/${APP_NAME}.jar # jar包的名字
JAVA_OUT=${APP_HOME}/logs/start.log  #应用的启动日志

# 创建出相关目录
mkdir -p ${APP_HOME}
mkdir -p ${APP_HOME}/logs
usage() {
    echo "Usage: $PROG_NAME {start|stop|restart}"
    exit 2
}

health_check() {
    exptime=0
    echo "checking ${HEALTH_CHECK_URL}"
    while true
        do
            status_code=`/usr/bin/curl -L -o /dev/null --connect-timeout 5 -s -w %{http_code}  ${HEALTH_CHECK_URL}`
            if [ "$?" != "0" ]; then
               echo -n -e "\rapplication not started"
            else
                echo "code is $status_code"
                if [ "$status_code" == "200" ];then
                    break
                fi
            fi
            sleep 1
            ((exptime++))

            echo -e "\rWait app to pass health check: $exptime..."

            if [ $exptime -gt ${APP_START_TIMEOUT} ]; then
                echo 'app start failed'
               exit 1
            fi
        done
    echo "check ${HEALTH_CHECK_URL} success"
}
start_application() {
    echo "starting java process"
    nohup java -jar ${JAR_NAME} > ${JAVA_OUT} 2>&1 &
    echo "started java process"
}

stop_application() {
   # 按完整 jar 路径找进程：只按应用名 mcp 匹配，会把命令行里带这个名字的其他 Java 进程一起杀掉。
   checkjavapid=`ps -ef | grep java | grep -F -- "${JAR_NAME}" | grep -v grep |grep -v 'deploy.sh'| awk '{print$2}'`

   if [[ ! $checkjavapid ]];then
      echo -e "\rno java process"
      return
   fi

   echo "stop java process"
   times=60
   for e in $(seq 60)
   do
        sleep 1
        COSTTIME=$(($times - $e ))
        checkjavapid=`ps -ef | grep java | grep -F -- "${JAR_NAME}" | grep -v grep |grep -v 'deploy.sh'| awk '{print$2}'`
        if [[ $checkjavapid ]];then
            kill -9 $checkjavapid
            echo -e  "\r        -- stopping java lasts `expr $COSTTIME` seconds."
        else
            echo -e "\rjava process has exited"
            break;
        fi
   done
   echo ""
}
start() {
    start_application
    health_check
}
stop() {
    stop_application
}
case "$ACTION" in
    start)
        start
    ;;
    stop)
        stop
    ;;
    restart)
        stop
        start
    ;;
    *)
        usage
    ;;
esac
