pipeline {
    agent any

    parameters {
        choice(name: 'APP_ENV', choices: ['dev', 'test'], description: 'Окружение приложения')
    }

    triggers {
        pollSCM('* * * * *')
    }

    stages {
        stage('Checkout') {
            steps {
                checkout scm
            }
        }

        stage('Build') {
            steps {
                bat 'mvn -B compile'
            }
        }

        stage('Static Analysis') {
            steps {
                bat 'mvn -B checkstyle:check'
            }
        }

        stage('Test') {
            steps {
                bat 'mvn -B test'
            }
        }

        stage('Package') {
            steps {
                bat 'mvn -B package -DskipTests'
            }
        }

        stage('Check JAR') {
            steps {
                bat 'if exist target\\hotel-system-1.0-SNAPSHOT.jar (echo JAR check: SUCCESS & dir target\\hotel-system-1.0-SNAPSHOT.jar) else (echo JAR check: FAILURE - file not found & exit /b 1)'
            }
        }

        stage('Check Configuration') {
            steps {
                script {
                    def selected = params.APP_ENV ?: 'dev'
                    if (!(selected in ['dev', 'test'])) {
                        error "Неподдерживаемое окружение: ${selected}. Допустимы только dev и test."
                    }
                    env.SELECTED_ENV = selected
                    echo "Selected environment: ${selected}"
                }
                withCredentials([string(credentialsId: 'hotel-admin-token', variable: 'APP_ADMIN_TOKEN')]) {
                    bat 'java -Dapp.config=config\\%SELECTED_ENV%.properties -jar target\\hotel-system-1.0-SNAPSHOT.jar check'
                }
            }
        }
    }
}
