pipeline {
    agent { label 'windows-docker' }

    options {
        skipDefaultCheckout()
    }

    environment {
        DOCKER_IMAGE = 'sekkah/affiliatelink'
    }

    stages {
        stage('Checkout') {
            steps {
                checkout scm
            }
        }

        stage('Build & Test') {
            steps {
                script {
                    if (isUnix()) {
                        sh 'mvn -B -ntp clean verify'
                    } else {
                        bat 'mvn -B -ntp clean verify'
                    }
                }
            }
            post {
                always {
                    junit testResults: 'target/surefire-reports/TEST-*.xml,target/failsafe-reports/TEST-*.xml',
                          allowEmptyResults: true
                    archiveArtifacts artifacts: 'target/site/jacoco/**', allowEmptyArchive: true
                }
            }
        }

        stage('Archive JAR') {
            steps {
                archiveArtifacts artifacts: 'target/*.jar', fingerprint: true
            }
        }

        stage('Build Docker Image') {
            steps {
                bat 'docker build -t %DOCKER_IMAGE%:build-%BUILD_NUMBER% .'
            }
        }

        stage('Push Docker Image') {
            steps {
                withCredentials([
                    usernamePassword(
                        credentialsId: 'dockerhub-credentials',
                        usernameVariable: 'DOCKER_USER',
                        passwordVariable: 'DOCKER_TOKEN'
                    )
                ]) {
                    powershell '''
                        $image = "${env:DOCKER_IMAGE}:build-$env:BUILD_NUMBER"
                        $dockerConfig = Join-Path ([IO.Path]::GetTempPath()) ("affiliatelink-docker-" + [guid]::NewGuid())
                        $configFile = Join-Path $dockerConfig 'config.json'
                        New-Item -ItemType Directory -Path $dockerConfig -ErrorAction Stop | Out-Null

                        try {
                            # Authenticate the push using a temporary Docker configuration.
                            $auth = [Convert]::ToBase64String([Text.Encoding]::UTF8.GetBytes("$($env:DOCKER_USER):$($env:DOCKER_TOKEN)"))
                            @{ auths = @{ 'https://index.docker.io/v1/' = @{ auth = $auth } } } |
                                ConvertTo-Json -Depth 4 -Compress |
                                Set-Content -LiteralPath $configFile -Encoding Ascii -ErrorAction Stop
                            docker --config $dockerConfig push $image
                            if ($LASTEXITCODE -ne 0) { throw 'Docker image push failed.' }
                        } finally {
                            Remove-Item -LiteralPath $configFile -Force -ErrorAction SilentlyContinue
                            [IO.Directory]::Delete($dockerConfig)
                        }
                    '''
                }
            }
        }

       stage('Deploy to AWS') {
           steps {
               withCredentials([
                   sshUserPrivateKey(
                       credentialsId: 'aws-ssh',
                       keyFileVariable: 'SSH_KEY',
                       usernameVariable: 'SSH_USER'
                   )
               ]) {
                   powershell '''
                       $ErrorActionPreference = 'Stop'

                       # Secure temporary SSH private key
                       $sid = [System.Security.Principal.WindowsIdentity]::GetCurrent().User

                       $acl = New-Object System.Security.AccessControl.FileSecurity
                       $acl.SetOwner($sid)
                       $acl.SetAccessRuleProtection($true, $false)

                       $rule = [System.Security.AccessControl.FileSystemAccessRule]::new(
                           $sid, "FullControl", "Allow"
                       )

                       $acl.AddAccessRule($rule)
                       Set-Acl -LiteralPath $env:SSH_KEY -AclObject $acl

                       # Deploy to AWS
                       ssh -o BatchMode=yes -o StrictHostKeyChecking=yes `
                           -i "$env:SSH_KEY" `
                           "$env:SSH_USER@affiliate.ysekkah.dev" `
                           "bash ~/affiliatelink/deploy.sh build-$env:BUILD_NUMBER"

                       if ($LASTEXITCODE -ne 0) {
                           throw 'Deployment failed.'
                       }
                   '''
               }
           }
       }
    }
}
