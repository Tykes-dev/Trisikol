import { BrowserRouter, Routes, Route, Navigate } from 'react-router-dom';
import { lazy, Suspense } from 'react';
import './styles/global.css';
import AuthProvider from './features/auth/AuthProvider';
import ProtectedRoute from './features/auth/ProtectedRoute';
import AppErrorBoundary from './components/common/AppErrorBoundary';

const Login = lazy(() => import('./pages/Login'));
const AccountEmailAction = lazy(() => import('./pages/AccountEmailAction'));
const PassengerHome = lazy(() => import('./pages/PassengerHome'));
const DriverTerminal = lazy(() => import('./pages/DriverTerminal'));
const AdminDashboard = lazy(() => import('./pages/AdminDashboard'));

function App() {
  return (
    <AppErrorBoundary><BrowserRouter>
      <AuthProvider>
      <Suspense fallback={<main className="route-loading" role="status">Opening TrisiKol…</main>}><Routes>
        {/* Default route goes to Login */}
        <Route path="/" element={<Navigate to="/login" replace />} />

        {/* The actual screens */}
        <Route path="/login" element={<Login />} />
        <Route path="/account-email" element={<AccountEmailAction />} />
        <Route path="/passenger" element={<ProtectedRoute role="PASSENGER"><PassengerHome /></ProtectedRoute>} />
        <Route path="/driver" element={<ProtectedRoute role="DRIVER"><DriverTerminal /></ProtectedRoute>} />

        {/* 2. Added the Admin route */}
        <Route path="/admin" element={<ProtectedRoute role="ADMIN"><AdminDashboard /></ProtectedRoute>} />
        <Route path="*" element={<Navigate to="/login" replace />} />
      </Routes></Suspense>
      </AuthProvider>
    </BrowserRouter></AppErrorBoundary>
  );
}

export default App;
