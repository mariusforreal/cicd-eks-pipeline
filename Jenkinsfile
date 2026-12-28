// CI/CD pipeline for RepoPulse: build, test, analyse, containerise, scan, publish, deploy, verify.
//
// What makes this different from a "push and hope" pipeline:
//   * tests really run and a coverage floor fails the build (the original skipped them)
//   * a SonarQube quality gate must pass before anything is packaged
//   * the image is scanned with Trivy; fixable HIGH/CRITICAL vulnerabilities fail the build
//   * images are tagged <build>-<commit> and ECR tags are immutable, so every deploy is traceable
//   * `helm upgrade --atomic` rolls back automatically if the new pods never become ready
//   * after deploy a smoke test hits the real load balancer, and a failure rolls the release back
//   * only the main branch deploys; branches and pull requests stop after the quality checks

pipeline {
    agent { label 'maven' }

    options {
        timestamps()
        ansiColor('xterm')
        timeout(time: 45, unit: 'MINUTES')
        buildDiscarder(logRotator(numToKeepStr: '15'))
        disableConcurrentBuilds(abortPrevious: true)
    }

    environment {
        AWS_REGION  = 'us-east-1'
        CLUSTER     = 'cicdeks-dev-eks'
        NAMESPACE   = 'repo-pulse'
        RELEASE     = 'repo-pulse'
        TRIVY_CACHE = '/home/jenkins/.cache/trivy'
        MAVEN_ARGS  = '-B -ntp'
    }

    stages {
        stage('Checkout') {
            steps {
                checkout scm
                script {
                    env.GIT_SHORT  = sh(returnStdout: true, script: 'git rev-parse --short=7 HEAD').trim()
                    env.IMAGE_TAG  = "${env.BUILD_NUMBER}-${env.GIT_SHORT}"
                    env.ACCOUNT_ID = sh(returnStdout: true, script: 'aws sts get-caller-identity --query Account --output text').trim()
                    env.ECR_REPO   = "${env.ACCOUNT_ID}.dkr.ecr.${env.AWS_REGION}.amazonaws.com/repo-pulse"
                    currentBuild.displayName = "#${env.BUILD_NUMBER} ${env.GIT_SHORT}"
                }
                echo "Building ${env.ECR_REPO}:${env.IMAGE_TAG}"
            }
        }

        stage('Build and test') {
            steps {
                dir('app') {
                    // verify = compile, run ALL tests, build the jar, enforce the coverage floor (80% lines).
                    sh "mvn ${MAVEN_ARGS} clean verify"
                }
            }
            post {
                always {
                    junit testResults: 'app/target/surefire-reports/*.xml', allowEmptyResults: false
                }
            }
        }

        stage('SonarQube analysis') {
            steps {
                dir('app') {
                    withSonarQubeEnv('sonarqube') {
                        sh """
                            mvn ${MAVEN_ARGS} org.sonarsource.scanner.maven:sonar-maven-plugin:5.9.0.7382:sonar \
                              -Dsonar.projectKey=repo-pulse \
                              -Dsonar.projectName=repo-pulse \
                              -Dsonar.coverage.jacoco.xmlReportPaths=target/site/jacoco/jacoco.xml
                        """
                    }
                }
            }
        }

        stage('Quality gate') {
            steps {
                timeout(time: 10, unit: 'MINUTES') {
                    // Fails the build if SonarQube's quality gate is red.
                    waitForQualityGate abortPipeline: true
                }
            }
        }

        stage('Build image') {
            steps {
                dir('app') {
                    sh """
                        docker build -f Dockerfile.ci \
                          --build-arg GIT_COMMIT=${env.GIT_COMMIT} \
                          --build-arg BUILD_DATE=\$(date -u +%FT%TZ) \
                          -t ${env.ECR_REPO}:${env.IMAGE_TAG} .
                    """
                }
            }
        }

        stage('Scan image') {
            steps {
                // Fail on fixable HIGH/CRITICAL vulnerabilities; ignore ones with no fix available yet.
                sh """
                    mkdir -p ${TRIVY_CACHE}
                    trivy image --cache-dir ${TRIVY_CACHE} --scanners vuln --severity HIGH,CRITICAL \
                      --ignore-unfixed --exit-code 1 --no-progress \
                      --format table ${env.ECR_REPO}:${env.IMAGE_TAG}
                """
            }
            post {
                always {
                    sh """
                        trivy image --cache-dir ${TRIVY_CACHE} --scanners vuln --severity HIGH,CRITICAL \
                          --ignore-unfixed --no-progress --format json \
                          --output trivy-report.json ${env.ECR_REPO}:${env.IMAGE_TAG} || true
                    """
                    archiveArtifacts artifacts: 'trivy-report.json', allowEmptyArchive: true
                }
            }
        }

        stage('Publish to ECR') {
            when { branch 'main' }
            steps {
                sh """
                    aws ecr get-login-password --region ${AWS_REGION} \
                      | docker login --username AWS --password-stdin ${env.ACCOUNT_ID}.dkr.ecr.${AWS_REGION}.amazonaws.com
                    docker push ${env.ECR_REPO}:${env.IMAGE_TAG}
                """
            }
        }

        stage('Deploy to EKS') {
            when { branch 'main' }
            steps {
                sh """
                    aws eks update-kubeconfig --region ${AWS_REGION} --name ${CLUSTER}
                    kubectl get namespace ${NAMESPACE} >/dev/null 2>&1 || kubectl create namespace ${NAMESPACE}

                    # --atomic: if the new pods do not become ready in time, Helm rolls back by itself.
                    helm upgrade --install ${RELEASE} helm/repo-pulse \
                      --namespace ${NAMESPACE} \
                      --set image.repository=${env.ECR_REPO} \
                      --set image.tag=${env.IMAGE_TAG} \
                      --set monitoring.serviceMonitor.enabled=true \
                      --set monitoring.alerts.enabled=true \
                      --atomic --wait --timeout 6m
                """
            }
        }

        stage('Smoke test') {
            when { branch 'main' }
            steps {
                script {
                    // Find the public load balancer, wait for it to serve THIS build, then probe it.
                    def host = ''
                    timeout(time: 10, unit: 'MINUTES') {
                        waitUntil(initialRecurrencePeriod: 10000) {
                            host = sh(returnStdout: true, script: """
                                kubectl -n ${NAMESPACE} get ingress ${RELEASE} \
                                  -o jsonpath='{.status.loadBalancer.ingress[0].hostname}' 2>/dev/null || true
                            """).trim()
                            if (!host) { return false }
                            def served = sh(returnStdout: true, script: "curl -s -m 5 http://${host}/api/v1/info || true").trim()
                            return served.contains(env.IMAGE_TAG)
                        }
                    }
                    env.APP_URL = "http://${host}"
                    sh """
                        set -e
                        curl -fsS -m 10 ${env.APP_URL}/actuator/health/readiness | grep -q '"status":"UP"'
                        curl -fsS -m 10 ${env.APP_URL}/index.html | grep -q 'RepoPulse'
                        curl -fsS -m 20 ${env.APP_URL}/api/v1/repos/hashicorp/terraform | grep -q '"fullName":"hashicorp/terraform"'
                        # A bad request must be rejected cleanly, not crash.
                        test "\$(curl -s -o /dev/null -w '%{http_code}' ${env.APP_URL}/api/v1/repos/-bad-/x)" = "400"
                    """
                    echo "Smoke test passed against ${env.APP_URL}"
                }
            }
            post {
                failure {
                    echo 'Smoke test failed: rolling the release back to the previous revision.'
                    sh "helm rollback ${RELEASE} --namespace ${NAMESPACE} --wait --timeout 5m || true"
                }
            }
        }
    }

    post {
        success {
            script {
                if (env.APP_URL) {
                    echo "Deployed ${env.IMAGE_TAG}: ${env.APP_URL}"
                }
            }
        }
        failure {
            echo "Build ${env.BUILD_NUMBER} failed. Nothing is deployed from a failed build; the previous release keeps serving."
        }
        cleanup {
            sh "docker rmi ${env.ECR_REPO}:${env.IMAGE_TAG} || true"
            sh 'docker image prune -f || true'
            cleanWs()
        }
    }
}

            }
        }

