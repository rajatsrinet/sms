import { BrowserRouter, Navigate, Outlet, Route, Routes } from 'react-router-dom';
import RequireAuth from './auth/RequireAuth';
import RequirePermission from './auth/RequirePermission';
import { P, STAFF_REGISTRATION } from './auth/permissions';
import NavBar from './components/NavBar';
import ContactPage from './pages/ContactPage';
import HomePage from './pages/HomePage';
import ProfilePage from './pages/ProfilePage';
import StaffListPage from './pages/staff/StaffListPage';
import StaffRegistrationPage from './pages/staff/StaffRegistrationPage';
import StudentListPage from './pages/student/StudentListPage';
import StudentRegistrationPage from './pages/student/StudentRegistrationPage';

function Layout() {
  return (
    <>
      <NavBar />
      <Outlet />
    </>
  );
}

export default function App() {
  return (
    <BrowserRouter>
      <Routes>
        <Route element={<Layout />}>
          <Route path="/contact" element={<ContactPage />} />
          <Route element={<RequireAuth />}>
            <Route path="/" element={<HomePage />} />
            <Route path="/profile" element={<ProfilePage />} />
            <Route element={<RequirePermission any={[P.REGISTER_STUDENT]} />}>
              <Route path="/student/registration" element={<StudentRegistrationPage />} />
            </Route>
            <Route element={<RequirePermission any={[P.VIEW_STUDENTS]} />}>
              <Route path="/student/display" element={<StudentListPage />} />
            </Route>
            <Route element={<RequirePermission any={STAFF_REGISTRATION} />}>
              <Route path="/staff/registration" element={<StaffRegistrationPage />} />
            </Route>
            <Route element={<RequirePermission any={[P.VIEW_STAFF]} />}>
              <Route path="/staff/display" element={<StaffListPage />} />
            </Route>
          </Route>
          <Route path="*" element={<Navigate to="/" />} />
        </Route>
      </Routes>
    </BrowserRouter>
  );
}
