(function() {
    'use strict';

    const API_BASE_URL = '/api/v1';

    let currentProduct = null;
    let authToken = null;

    function getProductIdFromUrl() {
        const urlParams = new URLSearchParams(window.location.search);
        return urlParams.get('productId');
    }

    function showLoading() {
        const overlay = document.getElementById('loading-overlay');
        if (overlay) {
            overlay.classList.remove('hidden');
            overlay.setAttribute('aria-hidden', 'false');
        }
    }

    function hideLoading() {
        const overlay = document.getElementById('loading-overlay');
        if (overlay) {
            overlay.classList.add('hidden');
            overlay.setAttribute('aria-hidden', 'true');
        }
    }

    function showError(message) {
        const resultSection = document.getElementById('payment-result');
        const resultMessage = document.getElementById('result-message');

        if (resultSection && resultMessage) {
            resultMessage.className = 'result-message error';
            resultMessage.textContent = message;
            resultSection.classList.add('visible');
        }
    }

    function showSuccess(message) {
        const resultSection = document.getElementById('payment-result');
        const resultMessage = document.getElementById('result-message');

        if (resultSection && resultMessage) {
            resultMessage.className = 'result-message success';
            resultMessage.textContent = message;
            resultSection.classList.add('visible');
        }
    }

    function clearResult() {
        const resultSection = document.getElementById('payment-result');
        const resultMessage = document.getElementById('result-message');

        if (resultSection && resultMessage) {
            resultMessage.className = 'result-message';
            resultMessage.textContent = '';
            resultSection.classList.remove('visible');
        }
    }

    function formatPrice(amount) {
        return new Intl.NumberFormat('ko-KR').format(amount);
    }

    function updateProductDisplay(product) {
        const nameEl = document.getElementById('product-name');
        const priceEl = document.getElementById('product-price');
        const descEl = document.getElementById('product-description');
        const stockEl = document.getElementById('product-stock');

        if (nameEl) nameEl.textContent = product.name;
        if (priceEl) priceEl.textContent = formatPrice(product.price);
        if (descEl) descEl.textContent = product.description || '';
        if (stockEl) {
            stockEl.textContent = product.stock > 0
                ? `In Stock: ${product.stock}`
                : 'Out of Stock';
            stockEl.className = product.stock > 0 ? 'product-stock in-stock' : 'product-stock out-of-stock';
        }
    }

    function updateAuthState(isLoggedIn) {
        const authSection = document.getElementById('auth-section');
        const payButton = document.getElementById('pay-button');

        if (authSection) {
            authSection.classList.toggle('hidden', isLoggedIn);
        }

        if (payButton && currentProduct) {
            payButton.disabled = !isLoggedIn || currentProduct.stock <= 0;
        }
    }

    async function loadProduct(productId) {
        if (!productId) {
            showError('Product ID is required. Please add ?productId=1 to the URL.');
            return null;
        }

        try {
            showLoading();
            clearResult();

            const response = await fetch(`${API_BASE_URL}/products/${productId}`);

            if (!response.ok) {
                if (response.status === 404) {
                    throw new Error('Product not found.');
                }
                throw new Error('Failed to load product information.');
            }

            const product = await response.json();
            currentProduct = product;
            updateProductDisplay(product);

            return product;
        } catch (error) {
            showError(error.message || 'Failed to load product. Please try again.');
            return null;
        } finally {
            hideLoading();
        }
    }

    async function login(username, password) {
        try {
            showLoading();
            clearResult();

            const response = await fetch(`${API_BASE_URL}/auth/login`, {
                method: 'POST',
                headers: {
                    'Content-Type': 'application/json'
                },
                body: JSON.stringify({ username, password })
            });

            if (!response.ok) {
                if (response.status === 401) {
                    throw new Error('Invalid username or password.');
                }
                throw new Error('Login failed. Please try again.');
            }

            const data = await response.json();
            authToken = data.token;
            localStorage.setItem('authToken', authToken);
            updateAuthState(true);

            return true;
        } catch (error) {
            showError(error.message || 'Login failed. Please try again.');
            return false;
        } finally {
            hideLoading();
        }
    }

    async function register(username, password) {
        try {
            showLoading();
            clearResult();

            const response = await fetch(`${API_BASE_URL}/auth/register`, {
                method: 'POST',
                headers: {
                    'Content-Type': 'application/json'
                },
                body: JSON.stringify({ username, password })
            });

            if (!response.ok) {
                const errorData = await response.json().catch(() => ({}));
                if (response.status === 409) {
                    throw new Error('Username already exists.');
                }
                throw new Error(errorData.message || 'Registration failed. Please try again.');
            }

            const data = await response.json();
            authToken = data.token;
            localStorage.setItem('authToken', authToken);
            updateAuthState(true);
            showSuccess('Registration successful! You can now proceed to payment.');

            return true;
        } catch (error) {
            showError(error.message || 'Registration failed. Please try again.');
            return false;
        } finally {
            hideLoading();
        }
    }

    async function initiatePayment() {
        if (!currentProduct) {
            showError('No product selected.');
            return null;
        }

        if (!authToken) {
            showError('Please login to continue.');
            return null;
        }

        try {
            showLoading();
            clearResult();

            const response = await fetch(`${API_BASE_URL}/payments`, {
                method: 'POST',
                headers: {
                    'Content-Type': 'application/json',
                    'Authorization': `Bearer ${authToken}`
                },
                body: JSON.stringify({ productId: currentProduct.id })
            });

            if (!response.ok) {
                if (response.status === 401) {
                    authToken = null;
                    localStorage.removeItem('authToken');
                    updateAuthState(false);
                    throw new Error('Session expired. Please login again.');
                }
                if (response.status === 409) {
                    throw new Error('Product is out of stock.');
                }
                const errorData = await response.json().catch(() => ({}));
                throw new Error(errorData.message || 'Failed to create payment.');
            }

            const payment = await response.json();
            return payment;
        } catch (error) {
            showError(error.message || 'Failed to initiate payment. Please try again.');
            return null;
        } finally {
            hideLoading();
        }
    }

    async function openPortOneCheckout(payment) {
        if (!payment) {
            showError('Payment information is missing.');
            return;
        }

        if (typeof PortOne === 'undefined') {
            showError('Payment system is not available. Please refresh the page.');
            return;
        }

        try {
            const response = await PortOne.requestPayment({
                storeId: 'storeKey---',
                channelKey: 'channelKey---',
                paymentId: `payment-${payment.id}-${Date.now()}`,
                orderName: payment.productName,
                totalAmount: payment.amount,
                currency: 'KRW',
                payMethod: 'CARD',
                customer: {
                    fullName: 'Customer',
                    phoneNumber: '01000000000',
                    email: 'customer@example.com'
                }
            });

            handlePaymentResult(payment, response);
        } catch (error) {
            if (error.code === 'USER_CANCEL') {
                showError('Payment was cancelled.');
            } else {
                showError(error.message || 'Payment failed. Please try again.');
            }
        }
    }

    async function handlePaymentResult(payment, portoneResponse) {
        if (!portoneResponse) {
            showError('No payment response received.');
            return;
        }

        if (portoneResponse.code) {
            showError(`Payment failed: ${portoneResponse.message || 'Unknown error'}`);
            return;
        }

        try {
            showLoading();

            const confirmResponse = await fetch(`${API_BASE_URL}/payments/${payment.id}/confirm`, {
                method: 'POST',
                headers: {
                    'Content-Type': 'application/json',
                    'Authorization': `Bearer ${authToken}`
                }
            });

            if (!confirmResponse.ok) {
                const errorData = await confirmResponse.json().catch(() => ({}));
                throw new Error(errorData.message || 'Failed to confirm payment.');
            }

            const confirmedPayment = await confirmResponse.json();

            if (confirmedPayment.status === 'APPROVED') {
                showSuccess('Payment completed successfully! Thank you for your purchase.');
                disablePayButton();
            } else if (confirmedPayment.status === 'FAILED') {
                showError('Payment verification failed. Please contact support.');
            } else {
                showError(`Payment status: ${confirmedPayment.status}`);
            }
        } catch (error) {
            showError(error.message || 'Failed to confirm payment. Please contact support.');
        } finally {
            hideLoading();
        }
    }

    function disablePayButton() {
        const payButton = document.getElementById('pay-button');
        if (payButton) {
            payButton.disabled = true;
            payButton.querySelector('.btn-text').textContent = 'Payment Complete';
        }
    }

    function setupEventListeners() {
        const loginForm = document.getElementById('login-form');
        const registerForm = document.getElementById('register-form');
        const showRegisterBtn = document.getElementById('show-register');
        const showLoginBtn = document.getElementById('show-login');
        const payButton = document.getElementById('pay-button');

        if (loginForm) {
            loginForm.addEventListener('submit', async function(e) {
                e.preventDefault();
                const username = document.getElementById('username').value;
                const password = document.getElementById('password').value;
                await login(username, password);
            });
        }

        if (registerForm) {
            registerForm.addEventListener('submit', async function(e) {
                e.preventDefault();
                const username = document.getElementById('reg-username').value;
                const password = document.getElementById('reg-password').value;
                await register(username, password);
            });
        }

        if (showRegisterBtn) {
            showRegisterBtn.addEventListener('click', function() {
                loginForm.classList.add('hidden');
                registerForm.classList.remove('hidden');
            });
        }

        if (showLoginBtn) {
            showLoginBtn.addEventListener('click', function() {
                registerForm.classList.add('hidden');
                loginForm.classList.remove('hidden');
            });
        }

        if (payButton) {
            payButton.addEventListener('click', async function() {
                clearResult();
                const payment = await initiatePayment();
                if (payment) {
                    await openPortOneCheckout(payment);
                }
            });
        }
    }

    function checkExistingAuth() {
        const storedToken = localStorage.getItem('authToken');
        if (storedToken) {
            authToken = storedToken;
            updateAuthState(true);
        }
    }

    async function init() {
        setupEventListeners();
        checkExistingAuth();

        const productId = getProductIdFromUrl();
        if (productId) {
            await loadProduct(productId);
        } else {
            showError('No product selected. Please add ?productId=1 to the URL.');
        }

        updateAuthState(!!authToken);
    }

    if (document.readyState === 'loading') {
        document.addEventListener('DOMContentLoaded', init);
    } else {
        init();
    }

    window.paymentApp = {
        loadProduct: loadProduct,
        initiatePayment: initiatePayment,
        openPortOneCheckout: openPortOneCheckout,
        handlePaymentResult: handlePaymentResult
    };
})();
